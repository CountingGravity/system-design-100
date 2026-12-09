package com.sd100.shortener.util;

import lombok.extern.slf4j.Slf4j;

/**
 * Converts numeric IDs to short base62 codes and back.
 * Alphabet: 0-9, a-z, A-Z (62 characters).
 */
@Slf4j
public final class Base62 {

    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private Base62() {}

    public static String encode(long n) {
        long input = n;
        if (n == 0) {
            log.debug("Encoding Base62 zero: input={}, output={}", input, "0");
            return "0";                       // loop below would return "" for 0
        }
        StringBuilder sb = new StringBuilder();
        while (n > 0) {
            sb.append(ALPHABET.charAt((int) (n % 62))); // last digit
            n /= 62;                                    // drop that digit
        }
        String encoded = sb.reverse().toString();
        log.debug("Base62 encoded: input={}, output={}", input, encoded);
        return encoded;
    }

    public static long decode(String code) {
        long n = 0;
        int invalidCharacterCount = 0;
        for (char c : code.toCharArray()) {
            int value = ALPHABET.indexOf(c);
            if (value < 0) {
                invalidCharacterCount++;
            }
            n = n * 62 + value;
        }
        log.debug("Base62 decoded: code={}, output={}, invalidCharacterCount={}",
                code, n, invalidCharacterCount);
        return n;
    }
}
