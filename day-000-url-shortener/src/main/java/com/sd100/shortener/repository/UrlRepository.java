package com.sd100.shortener.repository;

import com.sd100.shortener.domain.UrlMapping;
import io.lettuce.core.dynamic.annotation.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;

/**
 * TODO (step 4): Spring Data repository for UrlMapping.
 * You'll also need a way to get the next value from your ID sequence.
 */
public interface UrlRepository extends JpaRepository<UrlMapping, String> {
    @Query(value = "SELECT nextval('url_id_seq')", nativeQuery = true)
    long nextId();

    @Modifying
    @Query(value = """
        INSERT INTO url_shortener (code, long_url, expires_at, created_at, version)
        VALUES (:code, :longUrl, :expiresAt, now(), 0)
        ON CONFLICT (code) DO NOTHING
        """, nativeQuery = true)
    int insertIfAbsent(@Param("code")      String code,
                       @Param("longUrl")   String longUrl,
                       @Param("expiresAt") Instant expiresAt);
}
