package com.tuyenngoc.gameserver.fight;

/**
 * Server-side estimate of how long clients need to draw a shot. The server ends the turn on this
 * estimate alone: SHOOT_RESULT depends on the shooter's device and can be forged or never sent.
 */
public final class ShotTiming {
    // Client vẽ 1 điểm quỹ đạo mỗi nhịp update(); đo thực tế trên desktop 60 fps ~33,5 ms/điểm.
    // EXPLOSION_AND_FALL_MS = 2000 ms để dư cho hiệu ứng nổ, rơi, đạn có pha phụ (Magenta/Granos) và máy chậm hơn.
    static final long FRAME_MS = 33;
    static final long EXPLOSION_AND_FALL_MS = 2000;
    static final long MIN_MS = 2500;
    static final long MAX_MS = 30000;

    private ShotTiming() {
    }

    /**
     * @param longestTrajectory number of points of the longest bullet trajectory
     * @param volleys           number of volleys fired in this shot
     * @return time to wait before the next turn, in milliseconds
     */
    public static long estimateMs(int longestTrajectory, int volleys) {
        long flightMs = (long) longestTrajectory * Math.max(1, volleys) * FRAME_MS;
        return Math.min(MAX_MS, Math.max(MIN_MS, flightMs + EXPLOSION_AND_FALL_MS));
    }
}
