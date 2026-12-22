package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.BulletFactory;

/**
 * Nguồn duy nhất (Single Source of Truth) cho thông số vật lý đạn,
 * dùng chung giữa {@link BulletFactory} và {@link AimSolver}.
 */
public record BulletProfile(
        int windPercent,
        int gravity,
        int forceBonus,
        int startRadius,
        int startOffsetX,
        int startOffsetY,
        TrajectorySimulator simulator,
        boolean preferHighArc) {

    public BulletProfile(
            int windPercent, int gravity, int forceBonus,
            int startRadius, int startOffsetX, int startOffsetY,
            TrajectorySimulator simulator) {
        this(windPercent, gravity, forceBonus, startRadius, startOffsetX, startOffsetY, simulator, false);
    }

    public static final int DEFAULT_START_RADIUS = 20;

    public static BulletProfile parabolic(int windPercent, int gravity) {
        return new BulletProfile(windPercent, gravity, 0, DEFAULT_START_RADIUS, 0, 0, ParabolicSimulator.INSTANCE, false);
    }

    public static BulletProfile parabolicHighArc(int windPercent, int gravity) {
        return new BulletProfile(windPercent, gravity, 0, DEFAULT_START_RADIUS, 0, 0, ParabolicSimulator.INSTANCE, true);
    }

    public static BulletProfile parabolic(int windPercent, int gravity, int forceBonus) {
        return new BulletProfile(windPercent, gravity, forceBonus, DEFAULT_START_RADIUS, 0, 0, ParabolicSimulator.INSTANCE);
    }

    public static BulletProfile parabolic(int windPercent, int gravity, int forceBonus,
                                          int startRadius, int startOffsetX, int startOffsetY) {
        return new BulletProfile(windPercent, gravity, forceBonus, startRadius, startOffsetX, startOffsetY,
                ParabolicSimulator.INSTANCE);
    }

    /**
     * Lấy cấu hình vật lý theo {@code bullId}.
     *
     * @param bullId       mã đạn trong {@link BulletFactory}
     * @param trainingMode {@code true} nếu đang ở chế độ luyện tập (Magenta không cộng +5 lực)
     */
    public static BulletProfile forBulletId(int bullId, boolean trainingMode) {
        return switch (bullId) {
            case 0 -> parabolicHighArc(80, 100);                        // Gunner (ưu tiên siêu cao)
            case 1 -> parabolicHighArc(50, 50);                         // Aka (ưu tiên siêu cao)
            case 2 -> new BulletProfile(80, 60, 0, DEFAULT_START_RADIUS, 0, 0,
                    SpreadSimulator.of(0, 5, -5));                                                               // 3 tia
            case 6 -> parabolic(70, 90);                                // Item bom phá đất
            case 7 -> parabolic(70, 80);                                // Item lựu đạn
            case 8 -> parabolic(70, 70);                                // Item tơ nhện (đơn)
            case 9 -> new BulletProfile(40, 90, 0, DEFAULT_START_RADIUS, 0, 0,
                    SpreadSimulator.of(-2, 2, -6, 6));                                                           // King Kong
            case 10 -> parabolicHighArc(50, 80);                        // Rocket (ưu tiên siêu cao)
            case 11 -> parabolicHighArc(30, 90);                        // Granos (ưu tiên siêu cao)
            case 14 -> parabolic(10, 50);                               // Item laser
            case 17 -> new BulletProfile(30, 100, 0, DEFAULT_START_RADIUS, 0, 0, ApacheSimulator.INSTANCE);     // Apache
            case 19 -> new BulletProfile(20, 50, 0, DEFAULT_START_RADIUS, 0, 0, ChickySimulator.INSTANCE);      // Chicky
            case 21 -> new BulletProfile(10, 50, 0, DEFAULT_START_RADIUS, 0, 0, BoomerangSimulator.INSTANCE);   // Tazran
            case 33 -> parabolic(50, 80);                               // RobotSpider rocket
            case 36 -> parabolic(0, 80);                                // JumpOrFly
            case 40, 41 -> parabolic(10, 80, 0, 20, -20, -20);          // T-Rex laser / white
            case 42 -> parabolic(10, 0);                                // UFO laser
            case 43 -> parabolic(0, 100, 0, 20, 0, 50);                 // Balloon Gun Big
            case 44 -> parabolic(40, 40, 0, 20, 51, 40);                // Balloon Gun
            case 47 -> new BulletProfile(0, 0, 0, 30, 0, 0,
                    SpreadSimulator.of(0, 5, 10, 15, 20));                                                       // VenomousSpider
            case 49 -> new BulletProfile(40, 70, trainingMode ? 0 : 5, DEFAULT_START_RADIUS, 0, 0,
                    MagentaSimulator.INSTANCE);                                                                  // Magenta
            case 56 -> new BulletProfile(70, 70, 0, DEFAULT_START_RADIUS, 0, 0,
                    SpreadSimulator.of(0, -5, 5));                                                               // Item tơ nhện 2 (3 tia)
            default -> parabolic(80, 100);
        };
    }

    /**
     * Lấy cấu hình vật lý mặc định cho nhân vật chơi được ({@code characterId} 0..9).
     */
    public static BulletProfile forCharacter(int characterId, boolean trainingMode) {
        int bullId = BulletFactory.getDefaultBulletId(characterId);
        if (bullId < 0) {
            return parabolic(80, 100);
        }
        return forBulletId(bullId, trainingMode);
    }
}
