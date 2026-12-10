// =====================================================================
// v7 — Day 44 Part C: versioned cache values + tombstones (fixes M7)
// ---------------------------------------------------------------------
// What changed from v6:
//   ✅ UrlService no longer talks to Redis directly. All cache work goes
//      through VersionedCache (SRP): UrlService doesn't know the "v|url" format.
//   ✅ resolve(): a TOMBSTONE counts as a miss → load from DB.
//   ✅ loadFromDbAndCache(): the reader writes with putIfNotOlder(version):
//      a stale reader (older version) is REFUSED by the Lua script.
//   ✅ update(): flush() so Hibernate bumps the version NOW, then after
//      commit write a tombstone with that NEW version (instead of DEL).
//   ✅ delete(): load the row (to know its version), delete it, then after
//      commit write a tombstone with version + 1 (the row is gone, so
//      "one newer than the last real version").
//      repo.delete(entity) also checks @Version → two racing deletes/updates
//      can't silently clobber each other.
//
// Fixes:
//   ✅ M7  Slow-reader race → SlowReaderRaceTest turns GREEN.
//
// Known limits (good interview talking points):
//   ⚠ The fix only lasts as long as the tombstone (60 s). A reader paused
//     longer than that could still write stale data. Versioning shrinks the
//     danger window from 24 h to the tombstone TTL.
//   ⚠ If afterCommit's tombstone write fails (Redis down), we're back to the
//     old behaviour until the 24 h TTL. The TTL is still the backstop.
//   ⚠ Delete + re-create the same alias: the new row starts at version 0,
//     but the tombstone says 1, so for up to 60 s the new link can't be
//     cached (every read goes to Postgres). Still CORRECT, just slower.
//     Real fix: a version that never resets (a global sequence or timestamp).
// =====================================================================
package com.sd100.shortener.service;

import com.sd100.shortener.cache.VersionedCache;
import com.sd100.shortener.domain.UrlMapping;
import com.sd100.shortener.repository.UrlRepository;
import com.sd100.shortener.util.Base62;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class UrlService {
    private static final Duration MAX_TTL = Duration.ofHours(24);
    private static final Duration MIN_TTL = Duration.ofSeconds(1);
    private static final Pattern ALIAS = Pattern.compile("[A-Za-z0-9-]{3,32}");

    private final UrlRepository repo;
    private final VersionedCache cache;                         // ✅ replaces StringRedisTemplate
    private final CacheFillHook fillHook;
    private final ConcurrentHashMap<String, CompletableFuture<String>> inFlight = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------ create
    @Transactional
    public String shorten(String longUrl, String alias, Instant expiresAt) {
        String code;
        if (alias != null && !alias.isBlank()) {
            if (!ALIAS.matcher(alias).matches()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Alias must be 3-32 letters, digits or '-'");
            }
            if (repo.insertIfAbsent(alias, longUrl, expiresAt) == 0) {   // 0 rows → taken
                log.warn("Alias already exists: alias={}", alias);
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Alias already taken");
            }
            code = alias;
        } else {
            do {
                code = Base62.encode(repo.nextId());
            } while (repo.insertIfAbsent(code, longUrl, expiresAt) == 0);
        }
        log.info("Short URL created: code={}", code);
        return code;
    }

    // ------------------------------------------------------------------ read
    // Intentionally not transactional: cache hits should not need a DB connection.
    public String resolve(String code) {
        Optional<VersionedCache.Entry> hit = cache.get(code);
        if (hit.isPresent() && !hit.get().isTombstone()) {       // ✅ real value → done
            log.debug("Cache hit: code={}, version={}", code, hit.get().version());
            return hit.get().url();
        }
        // ✅ missing OR tombstone → go to the DB (still coalesced)
        log.debug("Cache miss: code={}, tombstone={}", code, hit.isPresent());

        CompletableFuture<String> mine = new CompletableFuture<>();
        CompletableFuture<String> existing = inFlight.putIfAbsent(code, mine);
        if (existing != null) {
            return waitFor(existing);
        }
        try {
            String url = loadFromDbAndCache(code);
            mine.complete(url);
            return url;
        } catch (RuntimeException e) {
            mine.completeExceptionally(e);
            log.warn("Cache load failed: code={}, error={}", code, e.getMessage());
            throw e;
        } finally {
            inFlight.remove(code, mine);
        }
    }

    private String loadFromDbAndCache(String code) {
        UrlMapping m = repo.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));

        Instant now = Instant.now();
        if (m.getExpiresAt() != null && !m.getExpiresAt().isAfter(now)) {
            throw new ResponseStatusException(HttpStatus.GONE, "Link expired");
        }
        Duration ttl = MAX_TTL;
        if (m.getExpiresAt() != null) {
            Duration left = Duration.between(now, m.getExpiresAt());
            if (left.compareTo(ttl) < 0) ttl = left;
        }
        if (ttl.compareTo(MIN_TTL) < 0) {
            return m.getLongUrl();                              // about to expire: don't cache
        }

        fillHook.beforeCacheFill(code);                         // tests pause here
        // ✅ carry the version we READ; Redis refuses us if a newer note is there
        boolean written = cache.putIfNotOlder(code, m.getVersion(), m.getLongUrl(), ttl);
        log.info("URL loaded: code={}, version={}, cached={}", code, m.getVersion(), written);
        return m.getLongUrl();                                  // the user still gets a correct answer
    }

    private String waitFor(CompletableFuture<String> f) {
        try {
            return f.get(2, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Try again");
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException re) throw re;
            throw new IllegalStateException(e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Interrupted");
        }
    }

    // ------------------------------------------------------------------ update
    @Transactional
    public void update(String code, String newUrl) {
        UrlMapping u = repo.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));
        u.setLongUrl(newUrl);
        repo.flush();                          // ✅ send the UPDATE now → Hibernate bumps u.version
        long newVersion = u.getVersion();      //    e.g. 0 → 1
        tombstoneAfterCommit(code, newVersion);
        log.info("URL update registered: code={}, newVersion={}", code, newVersion);
    }

    // ------------------------------------------------------------------ delete
    @Transactional
    public void delete(String code) {
        UrlMapping m = repo.findById(code)     // ✅ load it: we need its version
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));
        long tombstoneVersion = m.getVersion() + 1;   // row is gone: "newer than the last real version"
        repo.delete(m);                        // also checks @Version
        tombstoneAfterCommit(code, tombstoneVersion);
        log.info("URL deleted: code={}, tombstoneVersion={}", code, tombstoneVersion);
    }

    // ------------------------------------------------------------------ cache note
    private void tombstoneAfterCommit(String code, long version) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                try {
                    cache.tombstone(code, version);             // ✅ leave a note, don't wipe
                    log.debug("Tombstone written after commit: code={}, version={}", code, version);
                } catch (Exception e) {
                    log.warn("Tombstone write failed for {}", code, e);   // TTL is the backstop
                }
            }
        });
    }
}