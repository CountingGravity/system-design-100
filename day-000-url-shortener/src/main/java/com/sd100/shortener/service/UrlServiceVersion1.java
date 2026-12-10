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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.*;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class UrlServiceVersion1 {
    private static final Duration MAX_TTL = Duration.ofHours(24);
    private static final Duration MIN_TTL = Duration.ofSeconds(1);
    private static final Pattern ALIAS = Pattern.compile("[A-Za-z0-9-]{3,32}");
    private final UrlRepository repo;
    private final StringRedisTemplate redis;
    private final CacheFillHook fillHook;
    private final ConcurrentHashMap<String, CompletableFuture<String>> inFlight = new ConcurrentHashMap<>();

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
            if (repo.insertIfAbsent(alias ,longUrl,expiresAt)==0) {
                log.warn("Alias already exists: alias={}", alias);
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Alias already taken");
            }
            code = alias;
        } else {
            do {
                code = Base62.encode(repo.nextId());
            } while (repo.insertIfAbsent(code ,longUrl,expiresAt)==0);       // skip ids that clash with an alias
        }
        log.debug("Saving URL mapping: code={}, expiresAt={}", code, expiresAt);
        repo.save(new UrlMapping(code, longUrl, expiresAt));
        log.info("Short URL created: code={}", code);
        return code;
    }

    //@Transactional
    // Intentionally not transactional: cache hits should not need a database connection.
    public String resolve(String code) {
        String key = "url:" + code;

        String cached = redis.opsForValue().get(key);        // 1. try the cache
        if (cached != null) {
            log.debug("Cache hit: code={}", code);
            return cached;                                    //    hit → no DB call
        }
        log.debug("Cache miss: code={}", code);

        CompletableFuture<String> mine = new CompletableFuture<>();
        CompletableFuture<String> existing = inFlight.putIfAbsent(code, mine);
        if (existing != null) {
            log.debug("Waiting for in-flight cache load: code={}", code);
            return waitFor(existing);                          // someone is already loading → wait
        }
        try {                                                  // I'm the loader
            String url = loadFromDbAndCache(code, key);
            mine.complete(url);                                // wake up everyone waiting
            return url;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);                     // waiters get the same 404/410
            log.warn("Cache load failed: code={}, error={}", code, e.getMessage());
            throw e;
        } finally {
            inFlight.remove(code, mine);
        }
    }

    @Transactional
    public void delete(String code) {
        log.debug("Starting delete: code={}", code);
        if (!repo.existsById(code)) {
            log.warn("Delete requested for unknown code: code={}", code);
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code");
        }
        repo.deleteById(code);
        evictAfterCommit(code);
        log.info("URL deleted: code={} ", code);
    }

    private String loadFromDbAndCache(String code, String key) {
        log.info("Loading URL from database: code={}", code);

        UrlMapping m = repo.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));
        if (m.isExpired()) {
            log.warn("URL mapping has expired: code={}, expiresAt={}", code, m.getExpiresAt());
            throw new ResponseStatusException(HttpStatus.GONE, "Link expired");
        }
        Duration ttl = MAX_TTL;
        if (m.getExpiresAt() != null) {
            Duration left = Duration.between(Instant.now(), m.getExpiresAt());
            if (left.compareTo(ttl) < 0) ttl = left;
        }
        if (ttl.compareTo(MIN_TTL) < 0) {
            return m.getLongUrl();                              // ✅ about to expire: don't cache
        }

        fillHook.beforeCacheFill(code);
        redis.opsForValue().set(key, m.getLongUrl(), ttl);
        log.info("URL loaded and cached: code={}, ttlSeconds={}", code, ttl.getSeconds());
        return m.getLongUrl();
    }

    private String waitFor(CompletableFuture<String> f) {
        try {
            return f.get(2, TimeUnit.SECONDS);
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) throw re;
            throw e;
        } catch (TimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Try again");
        }catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re) throw re;
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted");
        }
    }

    @Transactional
    public void update(String code, String newUrl) {
        log.debug("Starting update: code={}, newUrlLength={}", code, newUrl == null ? 0 : newUrl.length());

        UrlMapping u = repo.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));
        u.setLongUrl(newUrl);
        evictAfterCommit(code);
        log.info("URL update registered: code={}", code);
    }

    public void evictAfterCommit(String code) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try {
                    Boolean deleted = redis.delete("url:" + code);
                    log.debug("Cache evicted after commit: code={}, deleted={}", code, deleted);
                } catch (Exception e) {
                    log.warn("cache evict failed for {}", code, e);   // the TTL is the backstop
                }
            }
        });
    }
}
