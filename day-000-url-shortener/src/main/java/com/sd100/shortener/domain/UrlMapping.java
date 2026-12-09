package com.sd100.shortener.domain;

import jakarta.persistence.*;
import lombok.*;
import lombok.extern.slf4j.Slf4j;

import java.time.Instant;

@Entity
@Table(name = "url_shortener")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@ToString
@Slf4j
public class UrlMapping {

    @Version
    private long version;

    @Id
    @Column(length = 32)
    private String code;

    @Column(name = "long_url", nullable = false, length = 2048)
    @Setter
    private String longUrl;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at")
    private Instant expiresAt;

    public UrlMapping(String code, String longUrl, Instant expiresAt) {
        this.code = code;
        this.longUrl = longUrl;
        this.expiresAt = expiresAt;
        this.createdAt = Instant.now();
        log.debug("URL mapping constructed: code={}, createdAt={}, expiresAt={}, longUrlLength={}",
                code, createdAt, expiresAt, longUrl == null ? 0 : longUrl.length());
    }
    public boolean isExpired() {
        boolean expired = expiresAt != null && Instant.now().isAfter(expiresAt);
        log.debug("Checked URL expiration: code={}, expired={}, expiresAt={}", code, expired, expiresAt);
        return expired;
    }

}
