package com.sd100.shortener;

import org.springframework.stereotype.Service;

@Service
public class UrlService {

    /** TODO (step 4): next sequence value -> Base62 -> save -> return code. Handle custom aliases. */
    public String shorten(String longUrl) {
        throw new UnsupportedOperationException("TODO");
    }

    /** TODO (step 4): look up the code; handle "not found" and "expired" differently. */
    public String resolve(String code) {
        throw new UnsupportedOperationException("TODO");
    }
}
