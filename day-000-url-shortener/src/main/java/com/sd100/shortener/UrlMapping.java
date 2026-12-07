package com.sd100.shortener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.Instant;

/**
 * TODO (step 4): JPA entity mapped to your urls table.
 * Fields to consider: code, longUrl, createdAt, expiresAt.
 */
@Entity
@Table(name = "url_shortener")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@ToString
public class UrlMapping {
    @Id
    @Column(length = 32)
    private String code;

    @Column(name = "long_url", nullable = false, length = 2048)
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
    }
    public boolean isExpired() {
        return expiresAt != null && Instant.now().isAfter(expiresAt);
    }

}
