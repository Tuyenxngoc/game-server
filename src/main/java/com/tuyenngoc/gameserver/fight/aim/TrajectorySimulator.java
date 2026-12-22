package com.tuyenngoc.gameserver.fight.aim;

/**
 * Chiến lược mô phỏng quỹ đạo cho một họ đạn (parabol, boomerang, laser, tách đạn...).
 */
@FunctionalInterface
public interface TrajectorySimulator {

    SimResult simulate(AimRequest request, BulletProfile profile, int angle, int force, int force2);

    default SimResult simulate(AimRequest request, BulletProfile profile, int angle, int force) {
        return simulate(request, profile, angle, force, 0);
    }

    /**
     * Số tia tối đa có thể trúng mục tiêu trong 1 phát bắn (1 với đạn đơn, > 1 với đạn bắn chùm).
     */
    default int maxHits() {
        return 1;
    }
}
