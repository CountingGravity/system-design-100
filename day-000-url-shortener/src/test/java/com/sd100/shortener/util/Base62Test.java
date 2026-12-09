package com.sd100.shortener.util;

import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** These fail until you implement Base62. Make them pass, then add your own edge cases. */
@Slf4j
class Base62Test {

    @Test
    void encodesKnownValues() {
        log.debug("Testing Base62 known encodings");
        assertEquals("0", Base62.encode(0));
        assertEquals("a", Base62.encode(10));
        assertEquals("Z", Base62.encode(61));
        assertEquals("10", Base62.encode(62));
    }

    @Test
    void roundTrips() {
        long[] samples = {1, 61, 62, 3_843, 3_844, 1_000_000_007L, 3_521_614_606_207L};
        for (long n : samples) {
            log.debug("Testing Base62 round trip: input={}", n);
            assertEquals(n, Base62.decode(Base62.encode(n)), "round trip failed for " + n);
        }
    }

    @Test
    void sevenCharactersCoverAboutThreePointFiveTrillionIds() {
        // 62^7 - 1 is the largest 7-character code
        assertEquals(7, Base62.encode(3_521_614_606_207L).length());
        assertEquals(8, Base62.encode(3_521_614_606_208L).length());
    }

    @Test
    void aliasExperiment() {
        log.info("Decoding alias sample: alias={}, decoded={}", "diwali-sale", Base62.decode("diwali-sale"));
        log.info("Decoding alias sample: alias={}, decoded={}", "diwalisale", Base62.decode("diwalisale"));
    }
}
