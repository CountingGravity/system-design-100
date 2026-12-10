package com.sd100.shortener.service;

import com.sd100.shortener.domain.UrlMapping;
import com.sd100.shortener.repository.UrlRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

class UrlServiceCacheTest {
    private static final String CODE = "test-code";
    private static final String OLD_URL = "https://example.com/old";
    private static final String NEW_URL = "https://example.com/new";
    private static final String CACHE_KEY = "url:" + CODE;

    private final Map<String, UrlMapping> mappings = new HashMap<>();
    private final Map<String, String> cache = new HashMap<>();
    private UrlRepository repo;
    private UrlService service;

    @BeforeEach
    void setUp() {
        repo = mock(UrlRepository.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        @SuppressWarnings("unchecked")
        ValueOperations<String, String> values = mock(ValueOperations.class);

        when(repo.existsById(anyString())).thenAnswer(invocation ->
                mappings.containsKey(invocation.getArgument(0)));
        when(repo.save(any(UrlMapping.class))).thenAnswer(invocation -> {
            UrlMapping mapping = invocation.getArgument(0);
            mappings.put(mapping.getCode(), mapping);
            return mapping;
        });
        when(repo.findById(anyString())).thenAnswer(invocation ->
                Optional.ofNullable(mappings.get(invocation.getArgument(0))));
        doAnswer(invocation -> {
            mappings.remove(invocation.getArgument(0));
            return null;
        }).when(repo).deleteById(anyString());

        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenAnswer(invocation -> cache.get(invocation.getArgument(0)));
        doAnswer(invocation -> {
            cache.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(values).set(anyString(), anyString(), any(Duration.class));
        when(redis.delete(anyString())).thenAnswer(invocation ->
                cache.remove(invocation.getArgument(0)) != null);

        //service = new UrlService(repo, redis,);
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void updateEvictsCachedUrlAndNextResolveReturnsUpdatedUrl() throws Exception {
        service.shorten(OLD_URL, CODE, null);
        assertEquals(OLD_URL, service.resolve(CODE));
        assertTrue(cache.containsKey(CACHE_KEY));

        TransactionSynchronizationManager.initSynchronization();
        service.update(CODE, NEW_URL);
        assertTrue(cache.containsKey(CACHE_KEY), "cache eviction waits until transaction commit");
        commitSynchronizations();

        assertFalse(cache.containsKey(CACHE_KEY));
        assertEquals(NEW_URL, service.resolve(CODE));
    }

    @Test
    void deleteEvictsCachedUrlAndNextResolveIsNotFound() {
        service.shorten(OLD_URL, CODE, null);
        assertEquals(OLD_URL, service.resolve(CODE));

        service.delete(CODE);

        assertFalse(cache.containsKey(CACHE_KEY));
        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class, () -> service.resolve(CODE));
        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
    }

    @Test
    void failedUpdateAfterChangingMappingLeavesOldCachedUrlUntouched() throws Exception {
        UrlMapping mapping = spy(new UrlMapping(CODE, OLD_URL, null));
        mappings.put(CODE, mapping);
        assertEquals(OLD_URL, service.resolve(CODE));

        doAnswer(invocation -> {
            invocation.callRealMethod();
            throw new IllegalStateException("simulated update failure");
        }).when(mapping).setLongUrl(NEW_URL);

        TransactionSynchronizationManager.initSynchronization();
        assertThrows(IllegalStateException.class, () -> service.update(CODE, NEW_URL));

        assertEquals(OLD_URL, cache.get(CACHE_KEY));
        assertEquals(OLD_URL, service.resolve(CODE));
    }

    private void commitSynchronizations() {
        for (TransactionSynchronization synchronization
                : TransactionSynchronizationManager.getSynchronizations()) {
            synchronization.afterCommit();
        }
        TransactionSynchronizationManager.clearSynchronization();
    }
}
