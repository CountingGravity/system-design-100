package com.sd100.shortener.api;

import com.sd100.shortener.config.AppProperties;
import com.sd100.shortener.service.UrlService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.validator.constraints.URL;
import org.springframework.data.crossstore.ChangeSetPersister;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@Slf4j
public class UrlController {

    public record CreateUrlRequest(
            @NotBlank @Size(max = 2048) String longUrl,
            String alias,
            Instant expiresAt) {}

    public record UpdateUrlRequest(@NotBlank @URL String longUrl) {}

    private final UrlService service;
    private final AppProperties props;


    @PostMapping("/api/v1/urls")
    public ResponseEntity<Map<String, String>> create(@Valid @RequestBody CreateUrlRequest req) {
        log.info("Create URL request received: alias={}, expiresAt={}, longUrlLength={}",
                req.alias(), req.expiresAt(), req.longUrl() == null ? 0 : req.longUrl().length());
        String code = service.shorten(req.longUrl(), req.alias(), req.expiresAt());
        log.info("Create URL request completed: code={}, shortUrl={}", code, props.baseUrl() + "/" + code);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("shortUrl", props.baseUrl() + "/" + code));
    }

    @GetMapping("/{code}")
    public ResponseEntity<Void> redirect(@PathVariable String code) {
        log.info("Redirect request received: code={}", code);
        String destination = service.resolve(code);
        log.info("Redirect resolved: code={}, destination={}", code, destination);
        return ResponseEntity.status(HttpStatus.FOUND)          // 302
                .location(URI.create(destination))
                .build();
    }

    @DeleteMapping("/api/v1/urls/{code}")
    public ResponseEntity<Void> delete(@PathVariable String code) {
        log.info("Delete URL request received: code={}", code);
        service.delete(code);
        log.info("Delete URL request completed: code={}", code);
        return ResponseEntity.noContent().build();   // 204
    }

    @PutMapping("/api/v1/urls/{code}")
    public ResponseEntity<Void> update(@PathVariable String code,@Valid @RequestBody UpdateUrlRequest req) throws ChangeSetPersister.NotFoundException {
        log.info("Update URL request received: code={}, longUrlLength={}",
                code, req.longUrl() == null ? 0 : req.longUrl().length());
        service.update(code,req.longUrl);
        log.info("Update URL request completed: code={}", code);
        return ResponseEntity.noContent().build();   // 204
    }
}
