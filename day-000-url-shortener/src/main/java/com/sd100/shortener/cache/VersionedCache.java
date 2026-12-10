package com.sd100.shortener.cache;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class VersionedCache {

    public static final Duration TOMBSTONE_TTL = Duration.ofSeconds(60);
    private static final String PREFIX = "url:";

    // "Write only if the board's version is not newer than mine" — in ONE step
    private static final RedisScript<Long> SET_IF_NOT_OLDER = new DefaultRedisScript<>("""
            local cur = redis.call('GET', KEYS[1])
            if cur then
              local curVer = tonumber(string.match(cur, '^(%d+)|'))
              if curVer and curVer > tonumber(ARGV[1]) then
                return 0
              end
            end
            redis.call('SET', KEYS[1], ARGV[1] .. '|' .. ARGV[2], 'PX', ARGV[3])
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    /** What's on the board. An empty url means tombstone. */
    public record Entry(long version, String url) {
        public boolean isTombstone() { return url.isEmpty(); }
    }

    /** Read the board. Empty = nothing usable (missing, or old pre-Part-C format). */
    public Optional<Entry> get(String code) {
        String raw = redis.opsForValue().get(PREFIX + code);
        if (raw == null) return Optional.empty();
        int bar = raw.indexOf('|');
        if (bar < 0) return Optional.empty();                    // old format → treat as miss
        try {
            long version = Long.parseLong(raw.substring(0, bar));
            return Optional.of(new Entry(version, raw.substring(bar + 1)));
        } catch (NumberFormatException e) {
            return Optional.empty();                             // garbage → treat as miss
        }
    }

    /** Reader: cache the URL unless the board already has a newer version. */
    public boolean putIfNotOlder(String code, long version, String url, Duration ttl) {
        Long result = redis.execute(SET_IF_NOT_OLDER, List.of(PREFIX + code),
                Long.toString(version), url, Long.toString(ttl.toMillis()));
        return result != null && result == 1L;
    }

    /** Writer: leave a "changed at version N" note instead of wiping. */
    public void tombstone(String code, long version) {
        putIfNotOlder(code, version, "", TOMBSTONE_TTL);
    }
}