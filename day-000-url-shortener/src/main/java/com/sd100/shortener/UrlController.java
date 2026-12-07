package com.sd100.shortener;

import org.springframework.web.bind.annotation.RestController;

/**
 * TODO (step 4):
 *   POST /api/v1/urls   body {longUrl, alias?, expiresAt?}  -> 201 {shortUrl}
 *   GET  /{code}                                             -> 302 Location: longUrl (404 / 410 otherwise)
 * Decide: 301 or 302? Write your reasoning in the README.
 */
@RestController
public class UrlController {
}
