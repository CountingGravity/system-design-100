package com.sd100.shortener;

/**
 * Converts numeric IDs to short base62 codes and back.
 * Alphabet: 0-9, a-z, A-Z (62 characters).
 */
public final class Base62 {

    private static final String ALPHABET =
            "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private Base62() {}

    public static String encode(long n) {
        if (n == 0) return "0";                       // loop below would return "" for 0
        StringBuilder sb = new StringBuilder();
        while (n > 0) {
            sb.append(ALPHABET.charAt((int) (n % 62))); // last digit
            n /= 62;                                    // drop that digit
        }
        return sb.reverse().toString();
    }

    public static long decode(String code) {
        long n = 0;
        for (char c : code.toCharArray()) {
            n = n * 62 + ALPHABET.indexOf(c);         // shift left one digit, add new one
        }
        return n;
    }
}
