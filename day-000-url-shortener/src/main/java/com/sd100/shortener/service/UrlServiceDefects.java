package com.sd100.shortener.service;

import com.sd100.shortener.domain.UrlMapping;
import com.sd100.shortener.repository.UrlRepository;
import com.sd100.shortener.util.Base62;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class UrlServiceDefects {
    private static final Duration MAX_TTL = Duration.ofHours(24);
    private static final Pattern ALIAS = Pattern.compile("[A-Za-z0-9-]{3,32}");
    private final UrlRepository repo;
    private final StringRedisTemplate redis;
    private final ConcurrentHashMap<String, CompletableFuture<String>> inFlight = new ConcurrentHashMap<>();

    //TODO Problem --> Two edits at once The second save silently overwrites the first
    //    // @Version column: the losing save gets a conflict error instead

    //TODO fix --> don't look first and save second. Ask the database to do both in one step:
    // "insert this row, but only if the code isn't taken.
    // " The database handles that atomically, so no other request can sneak in between.
    @Transactional
    public String shorten(String longUrl, String alias, Instant expiresAt) {
        log.debug("Starting shorten: alias={}, expiresAt={}, longUrlLength={}",
                alias, expiresAt, longUrl == null ? 0 : longUrl.length());
        String code;
        if (alias != null && !alias.isBlank()) {
            if (!ALIAS.matcher(alias).matches()) {
                log.warn("Alias validation failed: alias={}", alias);
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Alias must be 3-32 letters, digits or '-'");
            }
            if (repo.existsById(alias)) {
                log.warn("Alias already exists: alias={}", alias);
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Alias already taken");
            }
            code = alias;
        } else {
            do {
                code = Base62.encode(repo.nextId());
            } while (repo.existsById(code));       // skip ids that clash with an alias
        }
        log.debug("Saving URL mapping: code={}, expiresAt={}", code, expiresAt);
        repo.save(new UrlMapping(code, longUrl, expiresAt));
        log.info("Short URL created: code={}", code);
        return code;
    }

    //In your code, the first request becomes the loader. Every other request for the same code calls f.join() and waits for it. join() has no time limit. If the DB call hangs (the DB is overloaded, or a lock is stuck), then:
    //
    //every request for that code hangs,
    //each hanging request holds a server thread,
    //coalescing only kicks in for the hottest codes, so this hits your most popular link first,
    //Tomcat runs out of threads, and the whole service stops responding, not just that one link.
    //
    //The fix: give waiters a time limit. If the result doesn't arrive within 2 seconds, give up and return 503 Service Unavailable. The user gets an answer and the thread is freed.
//    private String waitFor(CompletableFuture<String> f) {
//        try {
//            return f.join();
//        } catch (CompletionException e) {
//            if (e.getCause() instanceof RuntimeException re) throw re;
//            throw e;
//        }
//    }

    //TODO Incorrect version

    // --> Reason
        /*deleteById only queues the delete. Postgres doesn't apply it until the method returns and
         the transaction commits. Until then, under READ_COMMITTED, other transactions still see the row.
         So a request that arrives between your redis.delete and the commit misses the cache,
         reads the still-visible row, and puts the deleted link back into Redis.
         It then keeps redirecting until the TTL expires.*/
    @Transactional
    public void delete(String code) {
        log.debug("Starting delete: code={}", code);
        if (!repo.existsById(code)) {
            log.warn("Delete requested for unknown code: code={}", code);
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code");
        }
        repo.deleteById(code);
        Boolean deletedKeys = redis.delete("url:" + code);
        log.info("URL deleted: code={} ", code);
    }
}
