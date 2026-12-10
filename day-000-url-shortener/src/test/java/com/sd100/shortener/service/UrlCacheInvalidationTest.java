package com.sd100.shortener.service;

import com.sd100.shortener.cache.VersionedCache;
import com.sd100.shortener.repository.UrlRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;
import static org.assertj.core.api.AssertionsForClassTypes.assertThatThrownBy;
import static org.mockito.Mockito.*;

@SpringBootTest
class UrlCacheInvalidationTest {

    @Autowired
    UrlService service;
    @Autowired
    VersionedCache cache;
    @Autowired
    StringRedisTemplate redis;
    @Autowired
    TransactionTemplate tx;
    @MockitoSpyBean
    UrlRepository repo;   // real repo, but we can count calls

    @BeforeEach
    void clean() {
        repo.deleteAll();
        var keys = redis.keys("url:*");                 // only our cache keys
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
        clearInvocations(repo);
    }

    @Test
    void updateIsVisibleImmediately() {
        service.shorten("https://old.example", "promo", null);
        assertThat(service.resolve("promo")).isEqualTo("https://old.example");
        assertThat(cache.get("promo").orElseThrow().url())
                .isEqualTo("https://old.example");                       // cache is warm (v0)

        service.update("promo", "https://new.example");

        var note = cache.get("promo").orElseThrow();
        assertThat(note.isTombstone()).isTrue();                         // tombstone, not a wipe
        assertThat(note.version()).isEqualTo(1L);                        // carries the NEW version

        assertThat(service.resolve("promo")).isEqualTo("https://new.example");
        assertThat(cache.get("promo").orElseThrow().url())
                .isEqualTo("https://new.example");                       // fresh reader replaced it
    }

    @Test
    void deleteStopsRedirectsImmediately() {
        service.shorten("https://x.example", "gone", null);
        service.resolve("gone");                                          // warm (v0)
        service.delete("gone");

        var note = cache.get("gone").orElseThrow();
        assertThat(note.isTombstone()).isTrue();                         // tombstone v0 + 1
        assertThat(note.version()).isEqualTo(1L);

        assertThatThrownBy(() -> service.resolve("gone"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("404");
    }

    @Test
    void rollbackKeepsOldValueInCache() {
        service.shorten("https://old.example", "roll", null);
        service.resolve("roll");                                          // warm (v0)

        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            service.update("roll", "https://new.example");
            throw new RuntimeException("boom");
        })).hasMessage("boom");

        var entry = cache.get("roll").orElseThrow();
        assertThat(entry.isTombstone()).isFalse();                       // no tombstone: never committed
        assertThat(entry.version()).isEqualTo(0L);
        assertThat(entry.url()).isEqualTo("https://old.example");
        assertThat(service.resolve("roll")).isEqualTo("https://old.example");
    }

    @Test
    void stampedeMakesOneDbCall() throws Exception {
        service.shorten("https://hot.example", "hot", null);
        clearInvocations(repo);

        int n = 200;
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(n)) {
            List<Future<String>> results = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                results.add(pool.submit(() -> { start.await(); return service.resolve("hot"); }));
            }
            start.countDown();                                         // release all 200 at once
            for (var f : results) assertThat(f.get()).isEqualTo("https://hot.example");
        }
        verify(repo, times(1)).findById("hot");
    }
}