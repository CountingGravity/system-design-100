package com.sd100.shortener.repository;

import com.sd100.shortener.domain.UrlMapping;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * TODO (step 4): Spring Data repository for UrlMapping.
 * You'll also need a way to get the next value from your ID sequence.
 */
public interface UrlRepository extends JpaRepository<UrlMapping, String> {
    @Query(value = "SELECT nextval('url_id_seq')", nativeQuery = true)
    long nextId();
}
