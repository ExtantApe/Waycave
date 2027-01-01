package com.extantape.waycave.preview;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RunePreviewTest {
    @Test
    void nothingLitFarAway() {
        assertEquals(0, RunePreview.lit(RunePreview.FAR));
        assertEquals(0, RunePreview.lit(40));
    }

    @Test
    void allLitFromNearIn() {
        assertEquals(12, RunePreview.lit(RunePreview.NEAR));
        assertEquals(12, RunePreview.lit(0.5));
    }

    @Test
    void runesLightOneByOneOnApproach() {
        int last = 0;
        for (double d = RunePreview.FAR; d >= RunePreview.NEAR; d -= 0.5) {
            int now = RunePreview.lit(d);
            assertTrue(now >= last, "never goes dimmer while walking closer");
            assertTrue(now - last <= 2, "no sudden flash of many runes at once");
            last = now;
        }
    }

    @Test
    void countdownIsFiveSeconds() {
        assertEquals(100, RunePreview.STAND_TICKS);
    }
}
