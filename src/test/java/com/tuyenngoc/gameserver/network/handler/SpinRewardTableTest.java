package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.network.handler.SpinMessageHandler;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpinRewardTableTest {

    @Test
    void xpRewardIsAlwaysOneOfTheFixedAmounts() {
        Set<Integer> allowed = Set.of(200, 500, 1_000, 3_000);
        long total = 0;
        int rolls = 50_000;
        for (int i = 0; i < rolls; i++) {
            int xp = SpinMessageHandler.pickWeighted(SpinMessageHandler.SPIN_XP_COUNTS);
            assertTrue(allowed.contains(xp), "Unexpected XP " + xp);
            total += xp;
        }
        // Kỳ vọng = 0,4*200 + 0,3*500 + 0,2*1.000 + 0,1*3.000 = 730 XP
        assertEquals(730.0, (double) total / rolls, 730.0 * 0.03);
    }

    @Test
    void xpIsTheDominantPrizeType() {
        int[] p = SpinMessageHandler.SPIN_TYPE_PROBABILITIES;
        int xp = p[SpinMessageHandler.TYPE_XP];
        for (int i = 0; i < p.length; i++) {
            if (i != SpinMessageHandler.TYPE_XP) {
                assertTrue(xp > p[i], "XP weight should exceed type " + i);
            }
        }
    }
}
