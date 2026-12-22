package com.tuyenngoc.gameserver.fight.aim;

/**
 * Mở rộng của {@link TrajectorySimulator} dành cho đạn 2 lực ({@code force} + {@code force2})
 * như Chicky (thả trứng) và Apache (tách 3 viên), cho phép tìm {@code force2} tối ưu trong 1 lần chạy đạn mẹ.
 */
public interface TwoStageSimulator extends TrajectorySimulator {

    int MIN_FORCE2 = 1;
    int MAX_FORCE2 = 30;

    /**
     * Dò {@code force2} tốt nhất trong [{@value #MIN_FORCE2}..{@value #MAX_FORCE2}] cho cặp {@code (angle, force)}.
     *
     * @return {@link ShotSolution} nếu có {@code force2} trúng mục tiêu, hoặc {@code null} nếu không trúng.
     */
    ShotSolution findSolution(AimRequest request, BulletProfile profile, int angle, int force);
}
