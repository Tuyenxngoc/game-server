package com.tuyenngoc.gameserver.util;

import com.tuyenngoc.gameserver.util.EquipmentStatRoller.RolledStats;
import com.tuyenngoc.gameserver.util.EquipmentStatRoller.Tier;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EquipmentStatRollerTest {

    private static final int ROLLS = 50_000;

    private static final byte[] GOLD_POINTS_MIN = {25, 25, 25, 25, 25};
    private static final byte[] GOLD_POINTS_MAX = {30, 30, 30, 30, 30};
    private static final byte[] GOLD_PERCENTS_MIN = {12, 12, 12, 12, 12};
    private static final byte[] GOLD_PERCENTS_MAX = {14, 14, 14, 14, 14};

    private static final byte[] SILVER_POINTS_MIN = {9, 20, 9, 9, 9};
    private static final byte[] SILVER_POINTS_MAX = {9, 25, 9, 9, 9};
    private static final byte[] SILVER_PERCENTS_MIN = {0, 6, 0, 0, 6};
    private static final byte[] SILVER_PERCENTS_MAX = {0, 8, 0, 0, 8};

    @Test
    void normalTierStaysNearMin() {
        Set<Byte> points = new HashSet<>();
        int percentAtMin = 0;
        for (int i = 0; i < ROLLS; i++) {
            RolledStats stats = rollGold(Tier.NORMAL);
            for (int n = 0; n < 5; n++) {
                points.add(stats.points()[n]);
                assertTrue(stats.percents()[n] == 12 || stats.percents()[n] == 13);
                if (stats.percents()[n] == 12) {
                    percentAtMin++;
                }
            }
        }
        assertEquals(Set.of((byte) 25, (byte) 26, (byte) 27), points);
        assertEquals(0.75, percentAtMin / (ROLLS * 5.0), 0.015);
    }

    @Test
    void goodTierIsHighButNeverEven() {
        Set<Byte> points = new HashSet<>();
        for (int i = 0; i < ROLLS; i++) {
            RolledStats stats = rollGold(Tier.GOOD);
            for (int n = 0; n < 5; n++) {
                points.add(stats.points()[n]);
                assertTrue(stats.percents()[n] == 12 || stats.percents()[n] == 13);
            }
            assertFalse(isAllNearMax(stats, GOLD_POINTS_MAX, GOLD_PERCENTS_MAX));

            RolledStats silver = rollSilver(Tier.GOOD);
            assertFalse(isAllNearMax(silver, new byte[]{10, 25, 10, 10, 10}, new byte[]{1, 8, 1, 1, 8}),
                    "Silver has only 3 rolled stats so an even roll must be broken up explicitly");
        }
        assertEquals(Set.of((byte) 27, (byte) 28, (byte) 29), points);
    }

    @Test
    void fineTierIsEvenAtOneBelowMax() {
        RolledStats stats = rollGold(Tier.FINE);

        assertArrayEquals(new byte[]{29, 29, 29, 29, 29}, stats.points());
        assertArrayEquals(new byte[]{13, 13, 13, 13, 13}, stats.percents());
    }

    @Test
    void rareTierMaxesOneToThreeStats() {
        int[] maxedCounts = new int[11];
        for (int i = 0; i < ROLLS; i++) {
            RolledStats stats = rollGold(Tier.RARE);
            int maxed = 0;
            for (int n = 0; n < 5; n++) {
                assertTrue(stats.points()[n] == 29 || stats.points()[n] == 30);
                assertTrue(stats.percents()[n] == 13 || stats.percents()[n] == 14);
                maxed += stats.points()[n] - 29 + stats.percents()[n] - 13;
            }
            maxedCounts[maxed]++;
        }
        assertEquals(0.60, maxedCounts[1] / (double) ROLLS, 0.015);
        assertEquals(0.30, maxedCounts[2] / (double) ROLLS, 0.015);
        assertEquals(0.10, maxedCounts[3] / (double) ROLLS, 0.015);
    }

    @Test
    void fixedStatsNeverChangeOnAnyTier() {
        for (Tier tier : Tier.values()) {
            for (int i = 0; i < 1_000; i++) {
                RolledStats stats = rollSilver(tier);
                for (int n : new int[]{0, 2, 3, 4}) {
                    assertEquals(9, stats.points()[n]);
                }
                for (int n : new int[]{0, 2, 3}) {
                    assertEquals(0, stats.percents()[n]);
                }
                assertTrue(stats.points()[1] >= 20 && stats.points()[1] <= 25);
                assertTrue(stats.percents()[1] >= 6 && stats.percents()[1] <= 8);
                assertTrue(stats.percents()[4] >= 6 && stats.percents()[4] <= 8);
            }
        }
    }

    @Test
    void narrowRangesNeverLeaveBounds() {
        byte[] min = {1, 1, 1, 1, 1};
        byte[] max = {2, 2, 2, 2, 2};
        for (Tier tier : Tier.values()) {
            for (int i = 0; i < 1_000; i++) {
                RolledStats stats = EquipmentStatRoller.roll(tier, min, max, min, min);
                for (int n = 0; n < 5; n++) {
                    assertTrue(stats.points()[n] >= 1 && stats.points()[n] <= 2);
                    assertEquals(1, stats.percents()[n]);
                }
            }
        }
    }

    @Test
    void tiersFollowConfiguredRates() {
        int even = 0;
        int maxed = 0;
        int belowGood = 0;
        for (int i = 0; i < ROLLS; i++) {
            RolledStats stats = EquipmentStatRoller.roll(
                    GOLD_POINTS_MIN, GOLD_POINTS_MAX, GOLD_PERCENTS_MIN, GOLD_PERCENTS_MAX);
            if (isAllNearMax(stats, GOLD_POINTS_MAX, GOLD_PERCENTS_MAX)) {
                even++;
            } else if (hasValue(stats.points(), 30) || hasValue(stats.percents(), 14)) {
                maxed++;
            } else if (hasValue(stats.points(), 25) || hasValue(stats.points(), 26)) {
                belowGood++;
            }
        }
        assertEquals(0.07, even / (double) ROLLS, 0.01);
        assertEquals(0.03, maxed / (double) ROLLS, 0.006);
        // Món bậc thường có cả 5 điểm bằng 27 (1/243) không phân biệt được với bậc khá
        assertEquals(0.60 * 242 / 243, belowGood / (double) ROLLS, 0.015);
    }

    private static RolledStats rollGold(Tier tier) {
        return EquipmentStatRoller.roll(tier, GOLD_POINTS_MIN, GOLD_POINTS_MAX, GOLD_PERCENTS_MIN, GOLD_PERCENTS_MAX);
    }

    private static RolledStats rollSilver(Tier tier) {
        return EquipmentStatRoller.roll(tier, SILVER_POINTS_MIN, SILVER_POINTS_MAX, SILVER_PERCENTS_MIN, SILVER_PERCENTS_MAX);
    }

    private static boolean isAllNearMax(RolledStats stats, byte[] pointsMax, byte[] percentsMax) {
        for (int n = 0; n < 5; n++) {
            if (stats.points()[n] != pointsMax[n] - 1 || stats.percents()[n] != percentsMax[n] - 1) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasValue(byte[] values, int value) {
        for (byte v : values) {
            if (v == value) {
                return true;
            }
        }
        return false;
    }
}
