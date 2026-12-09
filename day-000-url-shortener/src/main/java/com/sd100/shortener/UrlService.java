package com.sd100.shortener;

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
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class UrlService {
    private static final Duration MAX_TTL = Duration.ofSeconds(2);
    private static final Pattern ALIAS = Pattern.compile("[A-Za-z0-9-]{3,32}");
    private final UrlRepository repo;
    private final StringRedisTemplate redis;
    private final ConcurrentHashMap<String, CompletableFuture<String>> inFlight = new ConcurrentHashMap<>();

    @Transactional
    public String shorten(String longUrl, String alias, Instant expiresAt) {
        String code;
        if (alias != null && !alias.isBlank()) {
            if (!ALIAS.matcher(alias).matches()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Alias must be 3-32 letters, digits or '-'");
            }
            if (repo.existsById(alias)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Alias already taken");
            }
            code = alias;
        } else {
            do {
                code = Base62.encode(repo.nextId());
            } while (repo.existsById(code));       // skip ids that clash with an alias
        }
        repo.save(new UrlMapping(code, longUrl, expiresAt));
        return code;
    }

    //@Transactional
    // Intentionally not transactional: cache hits should not need a database connection.
    public String resolve(String code) {
        String key = "url:" + code;

        String cached = redis.opsForValue().get(key);        // 1. try the cache
        if (cached != null) {
            return cached;                                    //    hit → no DB call
        }

        CompletableFuture<String> mine = new CompletableFuture<>();
        CompletableFuture<String> existing = inFlight.putIfAbsent(code, mine);
        if (existing != null) {
            return waitFor(existing);                          // someone is already loading → wait
        }
        try {                                                  // I'm the loader
            String url = loadFromDbAndCache(code, key);
            mine.complete(url);                                // wake up everyone waiting
            return url;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);                     // waiters get the same 404/410
            throw e;
        } finally {
            inFlight.remove(code, mine);
        }
    }

    @Transactional
    public void delete(String code) {
        if (!repo.existsById(code)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code");
        }
        repo.deleteById(code);
        redis.delete("url:" + code);
    }

    private String loadFromDbAndCache(String code, String key) {
        log.info("CACHE MISS -> Postgres for {}", code);
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }  // TEMP

        UrlMapping m = repo.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));
        if (m.isExpired()) {
            throw new ResponseStatusException(HttpStatus.GONE, "Link expired");
        }
        Duration ttl = MAX_TTL;
        if (m.getExpiresAt() != null) {
            Duration left = Duration.between(Instant.now(), m.getExpiresAt());
            if (left.compareTo(ttl) < 0) ttl = left;
        }
        redis.opsForValue().set(key, m.getLongUrl(), ttl);
        return m.getLongUrl();
    }

    private String waitFor(CompletableFuture<String> f) {
        try {
            return f.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) throw re;
            throw e;
        }
    }
}
