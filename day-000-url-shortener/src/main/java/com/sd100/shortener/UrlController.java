package com.sd100.shortener;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.Instant;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class UrlController {

    public record CreateUrlRequest(
            @NotBlank @Size(max = 2048) String longUrl,
            String alias,
            Instant expiresAt) {}

    private final UrlService service;
    private final AppProperties props;


    @PostMapping("/api/v1/urls")
    public ResponseEntity<Map<String, String>> create(@Valid @RequestBody CreateUrlRequest req) {
        String code = service.shorten(req.longUrl(), req.alias(), req.expiresAt());

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("shortUrl", props.baseUrl() + "/" + code));
    }

    @GetMapping("/{code}")
    public ResponseEntity<Void> redirect(@PathVariable String code) {
        return ResponseEntity.status(HttpStatus.FOUND)          // 302
                .location(URI.create(service.resolve(code)))
                .build();
    }

    @DeleteMapping("/api/v1/urls/{code}")
    public ResponseEntity<Void> delete(@PathVariable String code) {
        service.delete(code);
        return ResponseEntity.noContent().build();   // 204
    }
}
