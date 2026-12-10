package com.sd100.shortener.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Part B: proves the slow-reader race.
 *
 *   1. Reader: cache miss → reads URL A from the DB → pauses at the hook
 *   2. Writer: updates to URL B → commits → afterCommit deletes the (empty) key
 *   3. Reader: continues → SETs the OLD URL A into Redis
 *
 * Expected today: RED (the bug exists). Part C turns it GREEN.
 *
 * Do NOT put @Transactional on this class: tests would roll back,
 * so afterCommit would never fire.
 */
@SpringBootTest
@Import(TestHookConfig.class)
class SlowReaderRaceTest {

    private static final String OLD_URL = "https://a.example";
    private static final String NEW_URL = "https://b.example";

    @Autowired UrlService service;
    @Autowired StringRedisTemplate redis;
    @Autowired SwitchableHook testHook;     // the SAME object UrlService holds

    @AfterEach
    void unplugHook() {
        testHook.reset();                   // don't leak the pause into other tests
    }

    @Test
    void slowReaderMustNotCacheStaleUrl() throws Exception {
        // ---- Arrange ------------------------------------------------------
        // A fresh alias every run: Postgres keeps rows between runs, so a fixed
        // alias would get 409 the second time. It also means no old cache entry.
        String code = "race-" + System.nanoTime();
        service.shorten(OLD_URL, code, null);

        CountDownLatch readerAtFill  = new CountDownLatch(1);  // gate 1: "reader is at the hook"
        CountDownLatch releaseReader = new CountDownLatch(1);  // gate 2: "reader may continue"

        testHook.set(c -> {                                    // runs on the READER thread
            readerAtFill.countDown();                          // open gate 1
            try {
                releaseReader.await(5, TimeUnit.SECONDS);      // wait for gate 2
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });

        // ---- Act 1: reader reads OLD_URL from the DB and stops at the hook --
        CompletableFuture<String> reader =
                CompletableFuture.supplyAsync(() -> service.resolve(code));
        assertTrue(readerAtFill.await(5, TimeUnit.SECONDS),
                "reader never reached the hook — is TestHookConfig imported and @Primary?");

        // ---- Act 2: writer updates to NEW_URL; afterCommit deletes the key --
        service.update(code, NEW_URL);

        // ---- Act 3: let the reader finish its SET ---------------------------
        releaseReader.countDown();
        String readerResult = reader.get(5, TimeUnit.SECONDS);

        // ---- Assert ----------------------------------------------------------
        // Sanity check: the reader really did read the old row before the update
        assertEquals(OLD_URL, readerResult, "reader should have read the old URL");

        // The real check: the cache must NOT keep the old URL after the update
        String cached = redis.opsForValue().get("url:" + code);
        assertNotEquals(OLD_URL, cached,
                "stale URL was cached after the update committed");
    }
}
