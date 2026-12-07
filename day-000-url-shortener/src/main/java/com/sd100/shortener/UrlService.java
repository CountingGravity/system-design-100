package com.sd100.shortener;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class UrlService {

    private static final Pattern ALIAS = Pattern.compile("[A-Za-z0-9-]{3,32}");
    private final UrlRepository repo;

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

    @Transactional
    public String resolve(String code) {
        UrlMapping m = repo.findById(code)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown code"));
        if (m.isExpired()) {
            throw new ResponseStatusException(HttpStatus.GONE, "Link expired");
        }
        return m.getLongUrl();
    }
}
