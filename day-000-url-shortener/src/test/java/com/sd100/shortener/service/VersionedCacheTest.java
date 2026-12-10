package com.sd100.shortener.service;

import com.sd100.shortener.cache.VersionedCache;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class VersionedCacheTest {

    private static final Duration TTL = Duration.ofMinutes(5);

    @Autowired
    VersionedCache cache;
    @Autowired StringRedisTemplate redis;

    private String freshCode() { return "vc-" + System.nanoTime(); }

    @Test
    void emptyBoardAcceptsAnyVersion() {
        String code = freshCode();
        assertTrue(cache.putIfNotOlder(code, 0, "https://a.example", TTL));
        assertEquals("https://a.example", cache.get(code).orElseThrow().url());
    }

    @Test
    void olderVersionIsRefused() {
        String code = freshCode();
        cache.putIfNotOlder(code, 2, "https://new.example", TTL);

        assertFalse(cache.putIfNotOlder(code, 1, "https://old.example", TTL));
        assertEquals("https://new.example", cache.get(code).orElseThrow().url());
    }

    @Test
    void tombstoneBlocksStaleReader() {          // the Part B race, in miniature
        String code = freshCode();
        cache.tombstone(code, 1);                // writer: "changed at v1"

        assertFalse(cache.putIfNotOlder(code, 0, "https://a.example", TTL));  // stale reader
        assertTrue(cache.get(code).orElseThrow().isTombstone());
    }

    @Test
    void sameVersionReaderReplacesTombstone() {
        String code = freshCode();
        cache.tombstone(code, 1);

        assertTrue(cache.putIfNotOlder(code, 1, "https://b.example", TTL));   // fresh reader
        assertEquals("https://b.example", cache.get(code).orElseThrow().url());
    }

    @Test
    void oldFormatValueIsTreatedAsMissAndReplaced() {
        String code = freshCode();
        redis.opsForValue().set("url:" + code, "https://pre-part-c.example");  // old style

        assertTrue(cache.get(code).isEmpty());
        assertTrue(cache.putIfNotOlder(code, 0, "https://a.example", TTL));
    }
}