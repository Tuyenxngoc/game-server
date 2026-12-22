package com.tuyenngoc.gameserver.fight;

import java.util.random.RandomGenerator;

/**
 * Rolls the per-turn wind sent to clients.
 *
 * <p>Wind is drawn as a magnitude and a direction instead of two independent axes, so the total strength is
 * capped per character and light wind is far more common than strong wind. Bullet physics ({@code windPercent},
 * gravity) must match the client, so the wind value is the only lever the server has.
 */
public final class WindGenerator {

    /**
     * Wind components exactly as sent in {@code Cmd.WIND}; positive {@code y} pushes bullets down.
     */
    public record Wind(byte x, byte y) {

        public static final Wind CALM = new Wind((byte) 0, (byte) 0);

        public boolean isCalm() {
            return x == 0 && y == 0;
        }
    }

    /**
     * @param maxMagnitude    upper bound of the horizontal wind, in the client's wind units
     * @param verticalPercent share of the magnitude applied to the vertical axis, 0..100
     */
    public record WindLimit(int maxMagnitude, int verticalPercent) {
    }

    // Trần gió được chọn bằng mô phỏng trên nền phẳng: với trần này mọi hướng gió vẫn giữ tầm bắn >= 750px
    // (đa số map PvP rộng 800px). Gunner tầm gốc ngắn nhất (946px) và windPercent cao nhất (80) nên phải thấp nhất.
    private static final WindLimit DEFAULT_LIMIT = new WindLimit(70, 50);
    private static final WindLimit GUNNER_LIMIT = new WindLimit(30, 50);
    private static final WindLimit ELECTICIAN_LIMIT = new WindLimit(60, 50);
    // Magenta giữ đúng trần cũ (±60 ngang, ±25 dọc): gió dọc làm lệch hướng tia laser.
    private static final WindLimit MAGENTA_LIMIT = new WindLimit(60, 42);

    private static final int CALM_CHANCE = 20;
    private static final int LIGHT_CHANCE = 40;
    private static final int MEDIUM_CHANCE = 30;

    // Biên độ mỗi bậc tính theo % của maxMagnitude; với trần 70 tương ứng nhẹ 5–25, vừa 25–45, mạnh 45–70.
    private static final int LIGHT_MIN_PERCENT = 7;
    private static final int MEDIUM_MIN_PERCENT = 36;
    private static final int STRONG_MIN_PERCENT = 64;

    private final RandomGenerator random;

    public WindGenerator(RandomGenerator random) {
        this.random = random;
    }

    public static WindLimit limitFor(int characterId) {
        return switch (characterId) {
            case 0 -> GUNNER_LIMIT;
            case 2 -> ELECTICIAN_LIMIT;
            case 9 -> MAGENTA_LIMIT;
            default -> DEFAULT_LIMIT;
        };
    }

    public Wind roll(int characterId) {
        WindLimit limit = limitFor(characterId);
        double magnitude = rollMagnitude(limit.maxMagnitude());
        if (magnitude == 0) {
            return Wind.CALM;
        }
        double angle = random.nextDouble(0, 2 * Math.PI);
        long x = Math.round(magnitude * Math.cos(angle));
        long y = Math.round(magnitude * Math.sin(angle) * limit.verticalPercent() / 100.0);
        return new Wind((byte) x, (byte) y);
    }

    private double rollMagnitude(int maxMagnitude) {
        int tier = random.nextInt(100);
        int minPercent;
        int maxPercent;
        if (tier < CALM_CHANCE) {
            return 0;
        } else if (tier < CALM_CHANCE + LIGHT_CHANCE) {
            minPercent = LIGHT_MIN_PERCENT;
            maxPercent = MEDIUM_MIN_PERCENT;
        } else if (tier < CALM_CHANCE + LIGHT_CHANCE + MEDIUM_CHANCE) {
            minPercent = MEDIUM_MIN_PERCENT;
            maxPercent = STRONG_MIN_PERCENT;
        } else {
            minPercent = STRONG_MIN_PERCENT;
            maxPercent = 100;
        }
        return maxMagnitude * random.nextDouble(minPercent, maxPercent) / 100.0;
    }
}
