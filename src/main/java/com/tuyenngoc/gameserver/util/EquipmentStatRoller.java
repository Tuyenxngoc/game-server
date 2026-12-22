package com.tuyenngoc.gameserver.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Rolls the bonus stats of a newly granted silver or gold equipment. A quality tier is picked for the whole item
 * first, then every stat is rolled within that tier, so an item is consistently weak or strong.
 */
public final class EquipmentStatRoller {

    private static final int STAT_COUNT = 5;

    // Độ rộng khoảng điểm ở bậc thường và khá (ví dụ 25-27 và 27-29 với khoảng 25-30)
    private static final int POINT_SPREAD = 2;
    private static final int NORMAL_PERCENT_BONUS_CHANCE = 25;
    private static final int GOOD_PERCENT_NEAR_MAX_CHANCE = 70;

    // Trọng số để món siêu hiếm có 1, 2 hoặc 3 chỉ số đạt max
    private static final int[] MAXED_STAT_WEIGHTS = {60, 30, 10};

    private static final Tier[] TIERS = Tier.values();
    private static final int[] TIER_WEIGHTS = {60, 30, 7, 3};

    private EquipmentStatRoller() {
    }

    /**
     * Quality tiers, in the order of {@link #TIER_WEIGHTS}. "Near max" means {@code max - 1}.
     */
    public enum Tier {
        /** Every stat close to its min. */
        NORMAL("Thô Sơ"),
        /** High stats, but never all near max. */
        GOOD("Tinh Xảo"),
        /** Every stat exactly near max. */
        FINE("Hoàn Mỹ"),
        /** Every stat near max, with one to three of them at max. */
        RARE("Tuyệt Tác");

        private final String displayName;

        Tier(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    /**
     * @param tier     quality tier the stats were rolled in
     * @param points   flat bonus per stat
     * @param percents percent bonus per stat
     */
    public record RolledStats(Tier tier, byte[] points, byte[] percents) {
    }

    /**
     * Rolls a random tier, then the stats. All arrays hold 5 values with {@code min <= max}; a stat whose min equals
     * its max is fixed and never changes.
     */
    public static RolledStats roll(byte[] pointsMin, byte[] pointsMax, byte[] percentsMin, byte[] percentsMax) {
        return roll(TIERS[RandomUtil.nextInt(TIER_WEIGHTS)], pointsMin, pointsMax, percentsMin, percentsMax);
    }

    static RolledStats roll(Tier tier, byte[] pointsMin, byte[] pointsMax, byte[] percentsMin, byte[] percentsMax) {
        List<Stat> stats = new ArrayList<>(STAT_COUNT * 2);
        for (int i = 0; i < STAT_COUNT; i++) {
            stats.add(new Stat(pointsMin[i], pointsMax[i], false));
        }
        for (int i = 0; i < STAT_COUNT; i++) {
            stats.add(new Stat(percentsMin[i], percentsMax[i], true));
        }

        for (Stat stat : stats) {
            stat.value = switch (tier) {
                case NORMAL -> rollNearMin(stat);
                case GOOD -> rollHigh(stat);
                case FINE, RARE -> stat.nearMax();
            };
        }
        if (tier == Tier.GOOD) {
            breakEvenRoll(stats);
        } else if (tier == Tier.RARE) {
            maxOutRandomStats(stats);
        }

        byte[] points = new byte[STAT_COUNT];
        byte[] percents = new byte[STAT_COUNT];
        for (int i = 0; i < STAT_COUNT; i++) {
            points[i] = (byte) stats.get(i).value;
            percents[i] = (byte) stats.get(STAT_COUNT + i).value;
        }
        return new RolledStats(tier, points, percents);
    }

    private static int rollNearMin(Stat stat) {
        int bonus = stat.percent
                ? (rollChance(NORMAL_PERCENT_BONUS_CHANCE) ? 1 : 0)
                : RandomUtil.nextInt(0, POINT_SPREAD);
        return Math.min(stat.min + bonus, stat.nearMax());
    }

    private static int rollHigh(Stat stat) {
        int penalty = stat.percent
                ? (rollChance(GOOD_PERCENT_NEAR_MAX_CHANCE) ? 0 : 1)
                : RandomUtil.nextInt(0, POINT_SPREAD);
        return Math.max(stat.nearMax() - penalty, stat.min);
    }

    // Đồ bạc chỉ có 3 chỉ số được random nên bậc khá khoảng 1/6 số lần sẽ ra đều hết như bậc đẹp;
    // phải hạ bớt một chỉ số, nếu không tỉ lệ bậc đẹp thực tế của đồ bạc sẽ cao hơn cấu hình.
    private static void breakEvenRoll(List<Stat> stats) {
        if (stats.stream().anyMatch(stat -> stat.value < stat.nearMax())) {
            return;
        }
        List<Stat> reducible = stats.stream().filter(stat -> stat.value > stat.min).toList();
        if (!reducible.isEmpty()) {
            reducible.get(RandomUtil.nextInt(reducible.size())).value--;
        }
    }

    private static void maxOutRandomStats(List<Stat> stats) {
        List<Stat> rollable = new ArrayList<>(stats.stream().filter(stat -> stat.min < stat.max).toList());
        Collections.shuffle(rollable, ThreadLocalRandom.current());
        int maxedCount = Math.min(RandomUtil.nextInt(MAXED_STAT_WEIGHTS) + 1, rollable.size());
        for (Stat stat : rollable.subList(0, maxedCount)) {
            stat.value = stat.max;
        }
    }

    private static boolean rollChance(int percent) {
        return RandomUtil.nextInt(100) < percent;
    }

    private static final class Stat {
        private final int min;
        private final int max;
        private final boolean percent;
        private int value;

        private Stat(int min, int max, boolean percent) {
            this.min = min;
            this.max = max;
            this.percent = percent;
        }

        private int nearMax() {
            return Math.max(min, max - 1);
        }
    }
}
