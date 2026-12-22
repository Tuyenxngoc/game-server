package com.tuyenngoc.gameserver.fight.aim;

/**
 * Bộ mô phỏng cho các loại đạn bắn nhiều tia lệch góc cùng lúc (3 tia, King Kong,
 * VenomousSpider, Item Tơ nhện 2...).
 *
 * <p>Mô phỏng từng tia bằng {@link ParabolicSimulator} và trả về tổng số tia trúng mục tiêu
 * ({@link SimResult#hitCount()}) để {@link AimSolver} chọn góc và lực tối ưu nhiều tia trúng nhất.
 */
public final class SpreadSimulator implements TrajectorySimulator {

    private final int[] angleOffsets;

    private SpreadSimulator(int[] angleOffsets) {
        this.angleOffsets = angleOffsets.clone();
    }

    public static SpreadSimulator of(int... angleOffsets) {
        return new SpreadSimulator(angleOffsets);
    }

    @Override
    public int maxHits() {
        return angleOffsets.length;
    }

    @Override
    public SimResult simulate(AimRequest request, BulletProfile profile, int angle, int force, int force2) {
        int hitCount = 0;
        int firstHitFrames = Integer.MAX_VALUE;
        int firstHitX = 0;
        int firstHitY = 0;
        int bestMinDistSq = Integer.MAX_VALUE;
        boolean allBlocked = true;

        for (int offset : angleOffsets) {
            SimResult ray = ParabolicSimulator.INSTANCE.simulate(request, profile, angle + offset, force, 0);
            if (!ray.blockedByTerrain()) {
                allBlocked = false;
            }
            if (ray.minDistSq() < bestMinDistSq) {
                bestMinDistSq = ray.minDistSq();
            }
            if (ray.hit()) {
                hitCount++;
                if (firstHitFrames == Integer.MAX_VALUE) {
                    firstHitFrames = ray.frames();
                    firstHitX = ray.hitX();
                    firstHitY = ray.hitY();
                }
            }
        }

        if (hitCount > 0) {
            return new SimResult(true, false, firstHitFrames, firstHitX, firstHitY, 0, hitCount);
        }
        return new SimResult(false, allBlocked, 0, 0, 0, bestMinDistSq, 0);
    }
}
