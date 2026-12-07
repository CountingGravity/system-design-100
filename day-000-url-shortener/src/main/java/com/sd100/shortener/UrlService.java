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
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
@Slf4j
public class UrlService {
    private static final Duration MAX_TTL = Duration.ofSeconds(2);
    private static final Pattern ALIAS = Pattern.compile("[A-Za-z0-9-]{3,32}");
    private final UrlRepository repo;
    private final StringRedisTemplate redis;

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
    //A transaction grabs a database connection the moment the method starts,
    // before your code even checks Redis.
    // Every cache hit would still hold a Postgres connection for no reason.
    public String resolve(String code) {
        String key = "url:" + code;

        String cached = redis.opsForValue().get(key);        // 1. try the cache
        if (cached != null) {
            return cached;                                    //    hit → no DB call
        }

        log.info("CACHE MISS -> Postgres for {}", code);
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }  // TEMP: fake slow query

        UrlMapping m = repo.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));
        if (m.isExpired()) {
            throw new ResponseStatusException(HttpStatus.GONE, "Link expired");
        }

        Duration ttl = MAX_TTL;                               // 3. store with a TTL

        if (m.getExpiresAt() != null) {
            Duration left = Duration.between(Instant.now(), m.getExpiresAt());
            if (left.compareTo(ttl) < 0) {
                ttl = left;
            }
        }
        redis.opsForValue().set(key, m.getLongUrl(), ttl);
        return m.getLongUrl();
    }

    @Transactional
    public void delete(String code) {
        if (!repo.existsById(code)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code");
        }
        repo.deleteById(code);
        redis.delete("url:" + code);
    }
}
