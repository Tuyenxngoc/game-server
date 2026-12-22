package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.util.Utils;

/**
 * Bộ tìm góc bắn và lực bắn chuẩn 100% khớp với vật lý rời rạc của game.
 *
 * <p>Kết hợp 2 pha:
 * <ol>
 *   <li><b>Hybrid:</b> Ước lượng nhanh lực bắn bằng công thức parabol giải tích tại các góc ưu tiên,
 *       sau đó tinh chỉnh cục bộ bằng {@link TrajectorySimulator} của {@link BulletProfile}.</li>
 *   <li><b>Fallback tối ưu:</b> Giới hạn vùng góc theo hướng mục tiêu, dò bước thô-mịn theo lực
 *       và cắt tỉa sớm khi đạn rơi vượt quá mục tiêu.</li>
 * </ol>
 *
 * <p>Với đạn nhiều tia ({@link TrajectorySimulator#maxHits()} &gt; 1 như 3 tia, King Kong, Apache,
 * VenomousSpider, Tơ nhện 2), bộ giải tự động tìm cặp {@code (angle, force[, force2])} sao cho
 * số tia trúng mục tiêu ({@link ShotSolution#hitCount()}) là lớn nhất, dừng sớm ngay khi trúng toàn bộ tia.
 */
public final class AimSolver {

    private static final int[] PRIORITY_ANGLES = {45, 60, 35, 70, 25, 78, 15, 83};
    /** Góc ưu tiên từ cao xuống thấp cho các nhân vật được thưởng sát thương siêu cao (Gunner, Aka, Rocket, Granos). */
    private static final int[] HIGH_ARC_PRIORITY_ANGLES = {85, 81, 77, 73, 68, 62, 55, 45};
    /** Giới hạn thời gian tối đa khi chưa tìm được nghiệm nào (tránh block fightLoop ở worst-case). */
    static final long MAX_SEARCH_NANOS = 150_000_000L;
    /** Giới hạn thời gian tinh chỉnh thêm tia sau khi đã có ít nhất 1 nghiệm trúng. */
    static final long REFINE_BUDGET_NANOS = 45_000_000L;

    private AimSolver() {
    }

    /**
     * Tìm góc và lực bắn chuẩn 100% tới mục tiêu (tối ưu tối đa số tia trúng với đạn nhiều tia).
     *
     * @return {@link ShotSolution} nếu tồn tại đường đạn trúng mục tiêu, hoặc {@code null} nếu không thể bắn trúng.
     */
    public static ShotSolution solveExact(AimRequest request, BulletProfile profile) {
        TrajectorySimulator simulator = profile.simulator();
        int minForce = request.minForce();
        int maxForce = request.maxForce();
        int targetHits = simulator.maxHits();
        boolean targetRight = request.targetX() >= request.shooterX();
        boolean preferHighArc = profile.preferHighArc();
        int[] priorityAngles = preferHighArc ? HIGH_ARC_PRIORITY_ANGLES : PRIORITY_ANGLES;

        ShotSolution best = null;
        long startNanos = System.nanoTime();

        // Pha 1: Hybrid - ước lượng lực bằng công thức parabol tại các góc ưu tiên rồi tinh chỉnh cục bộ
        for (int baseDeg : priorityAngles) {
            if (baseDeg < request.minAngle()) {
                continue;
            }
            if (isTimedOut(startNanos, best != null)) {
                return best;
            }
            int candidateAngle = targetRight ? baseDeg : (180 - baseDeg);
            int estForce = estimateForce(request, profile, candidateAngle);
            int fCenter = clamp(estForce, minForce, maxForce);

            ShotSolution localHit = searchLocalWindow(
                    request, profile, simulator,
                    candidateAngle, 3,
                    fCenter, 4,
                    minForce, maxForce,
                    targetHits, preferHighArc, startNanos, best != null
            );
            best = pickBetter(best, localHit, preferHighArc);
            if (isOptimal(best, targetHits, preferHighArc)) {
                return best;
            }
        }

        if (isTimedOut(startNanos, best != null)) {
            return best;
        }

        // Pha 2: Quét nửa mặt phẳng trên theo hướng mục tiêu (tôn trọng minAngle của nhân vật)
        ShotSolution upperHit = sweepAngles(
                request, profile, simulator,
                buildAngleSweep(targetRight, true, preferHighArc, request.minAngle()),
                targetHits, preferHighArc, best, startNanos
        );
        best = pickBetter(best, upperHit, preferHighArc);
        if (best != null || isTimedOut(startNanos, false)) {
            return best;
        }

        // Nửa dưới (bắn xuống vực) — chỉ quét khi nhân vật được phép bắn góc âm (minAngle < 0)
        if (request.minAngle() < 0) {
            ShotSolution lowerHit = sweepAngles(
                    request, profile, simulator,
                    buildAngleSweep(targetRight, false, false, request.minAngle()),
                    targetHits, preferHighArc, null, startNanos
            );
            if (lowerHit != null || isTimedOut(startNanos, false)) {
                return lowerHit;
            }
        }

        // Trường hợp gió ngược cực mạnh hoặc đạn boomerang cần bắn ngược hướng mục tiêu rồi quay lại
        if (request.windX() != 0 || simulator instanceof BoomerangSimulator) {
            return sweepAngles(
                    request, profile, simulator,
                    buildAngleSweep(!targetRight, true, preferHighArc, request.minAngle()),
                    targetHits, preferHighArc, null, startNanos
            );
        }

        return null;
    }

    /**
     * Ước lượng lực bắn ban đầu bằng phương trình chuyển động ném xiên (giải tích).
     */
    static int estimateForce(AimRequest request, BulletProfile profile, int angleDeg) {
        double rad = Math.toRadians(angleDeg);
        double cosA = Math.cos(rad);
        double sinA = Math.sin(rad);

        int startX = request.shooterX() + (profile.startRadius() * Utils.cos(angleDeg) >> 10) + profile.startOffsetX();
        int startY = request.shooterY() - 12 - (profile.startRadius() * Utils.sin(angleDeg) >> 10) + profile.startOffsetY();

        double dx = request.targetX() - startX;
        double dyUp = startY - request.targetY(); // > 0 nếu mục tiêu cao hơn
        double g = profile.gravity() / 100.0;
        double ax = (request.windX() * profile.windPercent() / 100.0) / 100.0;

        if (Math.abs(cosA) < 1e-4 || g <= 0) {
            return 15;
        }

        // Bù sơ bộ ảnh hưởng gió ngang dựa trên thời gian bay ước lượng
        double approxT = Math.sqrt(Math.max(1.0, Math.abs(2.0 * dx / g)));
        double effectiveDx = dx - 0.5 * ax * approxT * approxT;
        if (Math.abs(effectiveDx) < 1.0) {
            effectiveDx = dx;
        }

        double denom = 2.0 * cosA * cosA * (effectiveDx * (sinA / cosA) - dyUp);
        if (denom <= 1e-3) {
            return 15;
        }
        double v0Sq = (g * effectiveDx * effectiveDx) / denom;
        if (v0Sq <= 0) {
            return 15;
        }
        double v0 = Math.sqrt(v0Sq);
        return (int) Math.round(v0 - profile.forceBonus());
    }

    private static ShotSolution searchLocalWindow(
            AimRequest request, BulletProfile profile, TrajectorySimulator simulator,
            int centerAngle, int angleRadius,
            int centerForce, int forceRadius,
            int minForce, int maxForce,
            int targetHits, boolean preferHighArc, long startNanos, boolean alreadyHasSolution) {

        ShotSolution best = null;

        for (int da = 0; da <= angleRadius; da++) {
            int[] anglesToTry = (da == 0)
                    ? new int[]{fixAngle(centerAngle)}
                    : new int[]{fixAngle(centerAngle + da), fixAngle(centerAngle - da)};

            for (int ang : anglesToTry) {
                if (!request.isAngleAllowed(ang)) {
                    continue;
                }
                if (isTimedOut(startNanos, alreadyHasSolution || best != null)) {
                    return best;
                }
                for (int df = 0; df <= forceRadius; df++) {
                    if (df == 0) {
                        int f = clamp(centerForce, minForce, maxForce);
                        best = pickBetter(best, evaluateSingle(request, profile, simulator, ang, f), preferHighArc);
                        if (isOptimal(best, targetHits, preferHighArc)) {
                            return best;
                        }
                    } else {
                        int fPlus = centerForce + df;
                        if (fPlus >= minForce && fPlus <= maxForce) {
                            best = pickBetter(best, evaluateSingle(request, profile, simulator, ang, fPlus), preferHighArc);
                            if (isOptimal(best, targetHits, preferHighArc)) {
                                return best;
                            }
                        }
                        int fMinus = centerForce - df;
                        if (fMinus >= minForce && fMinus <= maxForce) {
                            best = pickBetter(best, evaluateSingle(request, profile, simulator, ang, fMinus), preferHighArc);
                            if (isOptimal(best, targetHits, preferHighArc)) {
                                return best;
                            }
                        }
                    }
                }
            }
        }
        return best;
    }

    private static ShotSolution sweepAngles(
            AimRequest request, BulletProfile profile, TrajectorySimulator simulator,
            int[] angles, int targetHits, boolean preferHighArc, ShotSolution initialBest, long startNanos) {

        int minForce = request.minForce();
        int maxForce = request.maxForce();
        ShotSolution best = initialBest;

        if (simulator instanceof TwoStageSimulator twoStage) {
            // Nếu đã có nghiệm từ Pha 1, bước nhảy góc 2° để tối ưu thêm tia mà vẫn giữ tốc độ realtime
            int angleStep = (best != null) ? 2 : 1;
            for (int i = 0; i < angles.length; i += angleStep) {
                if (isTimedOut(startNanos, best != null)) {
                    return best;
                }
                int ang = angles[i];
                for (int f = minForce; f <= maxForce; f += 2) {
                    if (isTimedOut(startNanos, best != null)) {
                        return best;
                    }
                    best = pickBetter(best, twoStage.findSolution(request, profile, ang, f), preferHighArc);
                    if (isOptimal(best, targetHits, preferHighArc)) {
                        return best;
                    }
                }
                for (int f = minForce + 1; f <= maxForce; f += 2) {
                    if (isTimedOut(startNanos, best != null)) {
                        return best;
                    }
                    best = pickBetter(best, twoStage.findSolution(request, profile, ang, f), preferHighArc);
                    if (isOptimal(best, targetHits, preferHighArc)) {
                        return best;
                    }
                }
            }
            return best;
        }

        for (int ang : angles) {
            if (isTimedOut(startNanos, best != null)) {
                return best;
            }
            int bestForce = minForce;
            int bestDistSq = Integer.MAX_VALUE;
            boolean[] tested = new boolean[maxForce + 1];

            // Bước nhảy thô: tìm lực đưa đạn gần mục tiêu nhất
            for (int f = minForce; f <= maxForce; f += 3) {
                tested[f] = true;
                SimResult res = simulator.simulate(request, profile, ang, f);
                if (res.hit()) {
                    best = pickBetter(best, toSolution(ang, f, res), preferHighArc);
                    if (isOptimal(best, targetHits, preferHighArc)) {
                        return best;
                    }
                }
                if (res.minDistSq() < bestDistSq) {
                    bestDistSq = res.minDistSq();
                    bestForce = f;
                }
            }

            // Dò mịn xung quanh bestForce (±2)
            for (int f = Math.max(minForce, bestForce - 2); f <= Math.min(maxForce, bestForce + 2); f++) {
                if (tested[f]) {
                    continue;
                }
                tested[f] = true;
                SimResult res = simulator.simulate(request, profile, ang, f);
                if (res.hit()) {
                    best = pickBetter(best, toSolution(ang, f, res), preferHighArc);
                    if (isOptimal(best, targetHits, preferHighArc)) {
                        return best;
                    }
                }
            }

            // Với đạn đơn hoặc khi chưa có nghiệm tối ưu, quét nốt các lực còn lại của góc này
            if (best == null || (preferHighArc && best.superTier() < 2)) {
                for (int f = minForce; f <= maxForce; f++) {
                    if (tested[f]) {
                        continue;
                    }
                    SimResult res = simulator.simulate(request, profile, ang, f);
                    if (res.hit()) {
                        best = pickBetter(best, toSolution(ang, f, res), preferHighArc);
                        if (isOptimal(best, targetHits, preferHighArc)) {
                            return best;
                        }
                    }
                }
            }
        }
        return best;
    }

    private static int[] buildAngleSweep(boolean targetRight, boolean upperHalf, boolean preferHighArc, int minAngle) {
        if (upperHalf) {
            int lowElev = Math.max(0, minAngle);
            int count = 90 - lowElev;
            int[] angles = new int[count];
            if (preferHighArc) {
                // Quét từ góc cao nhất (89° -> lowElev nếu bắn phải, 91° -> 180-lowElev nếu bắn trái)
                for (int i = 0; i < count; i++) {
                    int elev = 89 - i;
                    angles[i] = targetRight ? elev : (180 - elev);
                }
                return angles;
            }
            int center = Math.max(lowElev, 45);
            int idx = 0;
            angles[idx++] = targetRight ? center : (180 - center);
            for (int d = 1; d < 90 && idx < count; d++) {
                if (center + d < 90 && idx < count) {
                    int elev = center + d;
                    angles[idx++] = targetRight ? elev : (180 - elev);
                }
                if (center - d >= lowElev && idx < count) {
                    int elev = center - d;
                    angles[idx++] = targetRight ? elev : (180 - elev);
                }
            }
            return angles;
        }
        int negCount = Math.max(0, -minAngle);
        int[] angles = new int[negCount];
        for (int i = 0; i < negCount; i++) {
            // elev = -(i + 1), từ -1° đến minAngle
            angles[i] = targetRight ? (359 - i) : (181 + i);
        }
        return angles;
    }

    private static ShotSolution evaluateSingle(
            AimRequest request, BulletProfile profile, TrajectorySimulator simulator, int angle, int force) {
        if (simulator instanceof TwoStageSimulator twoStage) {
            return twoStage.findSolution(request, profile, angle, force);
        }
        SimResult res = simulator.simulate(request, profile, angle, force);
        if (res.hit()) {
            return toSolution(angle, force, res);
        }
        return null;
    }

    private static ShotSolution toSolution(int angle, int force, SimResult res) {
        return new ShotSolution(angle, force, 0, res.frames(), res.hitX(), res.hitY(), res.hitCount(), res.dropHeight());
    }

    private static boolean isOptimal(ShotSolution solution, int targetHits, boolean preferHighArc) {
        if (solution == null || solution.hitCount() < targetHits) {
            return false;
        }
        return !preferHighArc || solution.superTier() >= 2;
    }

    private static ShotSolution pickBetter(ShotSolution current, ShotSolution candidate, boolean preferHighArc) {
        if (candidate == null) {
            return current;
        }
        if (current == null) {
            return candidate;
        }
        if (candidate.hitCount() != current.hitCount()) {
            return candidate.hitCount() > current.hitCount() ? candidate : current;
        }
        if (preferHighArc) {
            int candTier = candidate.superTier();
            int currTier = current.superTier();
            if (candTier != currTier) {
                return candTier > currTier ? candidate : current;
            }
            if (candidate.dropHeight() != current.dropHeight()) {
                return candidate.dropHeight() > current.dropHeight() ? candidate : current;
            }
        }
        // Cùng số tia trúng (và cùng bậc siêu cao): ưu tiên phát bắn bay nhanh hơn
        return candidate.framesToHit() < current.framesToHit() ? candidate : current;
    }

    private static boolean isTimedOut(long startNanos, boolean hasSolution) {
        long elapsed = System.nanoTime() - startNanos;
        return elapsed >= (hasSolution ? REFINE_BUDGET_NANOS : MAX_SEARCH_NANOS);
    }

    private static int fixAngle(int angle) {
        return ((angle % 360) + 360) % 360;
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
