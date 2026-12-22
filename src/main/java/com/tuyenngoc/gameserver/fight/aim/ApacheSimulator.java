package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.bullet.ApaBullet;
import com.tuyenngoc.gameserver.util.Utils;

/**
 * Bộ mô phỏng đạn 2 lực của Apache ({@link ApaBullet}).
 *
 * <p>Đạn mẹ bay theo parabol ({@code wind=30, g=100}). Tại frame {@code == force2},
 * đạn mẹ biến mất và tách thành 3 viên đạn con tại điểm {@code trajectory.getLast()}
 * (tọa độ trước bước di chuyển của frame {@code force2}), lệch nhau 15° với vận tốc chia đôi ({@code >> 11}).
 */
public final class ApacheSimulator implements TwoStageSimulator {

    public static final ApacheSimulator INSTANCE = new ApacheSimulator();
    private static final int HARD_FRAME_LIMIT = 600;
    private static final int CHILD_WIND_PERCENT = 30;
    private static final int CHILD_GRAVITY = 100;
    /** Ưu tiên kiểm tra viên giữa (offset 0°) trước, rồi mới tới ±15°. */
    private static final int[] CHILD_ANGLE_OFFSETS = {0, -15, 15};
    /** Nếu viên giữa (0°) trượt xa mục tiêu hơn 180px thì bỏ qua 2 viên ±15° để giảm chi phí tìm kiếm. */
    private static final int SIDE_RAY_PRUNE_DIST_SQ = 180 * 180;

    private ApacheSimulator() {
    }

    @Override
    public int maxHits() {
        return CHILD_ANGLE_OFFSETS.length;
    }

    @Override
    public SimResult simulate(AimRequest request, BulletProfile profile, int angle, int force, int force2) {
        int totalForce = force + profile.forceBonus();
        int cos = Utils.cos(angle);
        int sin = Utils.sin(angle);

        int x = request.shooterX() + (profile.startRadius() * cos >> 10) + profile.startOffsetX();
        int y = request.shooterY() - 12 - (profile.startRadius() * sin >> 10) + profile.startOffsetY();
        int vx = (totalForce * cos) >> 10;
        int vy = -((totalForce * sin) >> 10);

        int wx = request.windX() * profile.windPercent() / 100;
        int wy = request.windY() * profile.windPercent() / 100;
        int gravity = profile.gravity();

        int accWx = 0;
        int accWy = 0;
        int accG = 0;

        SegmentTracer.TraceState trace = new SegmentTracer.TraceState();
        int mapWidth = request.mapWidth();
        int mapHeight = request.mapHeight();

        for (int frame = 1; frame <= HARD_FRAME_LIMIT; frame++) {
            if (Bullet.isOutOfBounds((byte) 17, x, y, mapWidth, mapHeight)) {
                break;
            }

            int preX = x;
            int preY = y;
            int nx = x + vx;
            int ny = y + vy;

            SegmentTracer.trace(x, y, nx, ny, request, trace);
            if (trace.status == 1) {
                return new SimResult(true, false, frame, trace.hitX, trace.hitY, 0);
            }
            if (trace.status == -1) {
                if (frame == force2) {
                    return simulateChildren(trace.hitX, trace.hitY, angle, totalForce, request, frame, trace.minDistSq);
                }
                return new SimResult(false, true, frame, trace.hitX, trace.hitY, trace.minDistSq);
            }

            accWx += wx;
            accWy += wy;
            accG += gravity;
            if (Math.abs(accWx) >= 100) {
                vx += accWx / 100;
                accWx %= 100;
            }
            if (Math.abs(accWy) >= 100) {
                vy += accWy / 100;
                accWy %= 100;
            }
            if (Math.abs(accG) >= 100) {
                vy += accG / 100;
                accG %= 100;
            }

            if (force2 >= MIN_FORCE2 && frame == force2) {
                // Khi chưa va chạm, trajectory.getLast() trong Bullet.update() là (preX, preY)
                return simulateChildren(preX, preY, angle, totalForce, request, frame, trace.minDistSq);
            }

            x = nx;
            y = ny;

            if (wy >= 0 && vy > 0 && y > request.targetY() + request.targetHalfH() + 40) {
                break;
            }
        }

        return new SimResult(false, false, HARD_FRAME_LIMIT, x, y, trace.minDistSq);
    }

    @Override
    public ShotSolution findSolution(AimRequest request, BulletProfile profile, int angle, int force) {
        int totalForce = force + profile.forceBonus();
        int cos = Utils.cos(angle);
        int sin = Utils.sin(angle);

        int x = request.shooterX() + (profile.startRadius() * cos >> 10) + profile.startOffsetX();
        int y = request.shooterY() - 12 - (profile.startRadius() * sin >> 10) + profile.startOffsetY();
        int vx = (totalForce * cos) >> 10;
        int vy = -((totalForce * sin) >> 10);

        int wx = request.windX() * profile.windPercent() / 100;
        int wy = request.windY() * profile.windPercent() / 100;
        int gravity = profile.gravity();

        int accWx = 0;
        int accWy = 0;
        int accG = 0;

        SegmentTracer.TraceState trace = new SegmentTracer.TraceState();
        int mapWidth = request.mapWidth();
        int mapHeight = request.mapHeight();

        ShotSolution best = null;

        for (int frame = 1; frame <= MAX_FORCE2; frame++) {
            if (Bullet.isOutOfBounds((byte) 17, x, y, mapWidth, mapHeight)) {
                break;
            }

            int preX = x;
            int preY = y;
            int nx = x + vx;
            int ny = y + vy;

            SegmentTracer.trace(x, y, nx, ny, request, trace);
            if (trace.status == 1) {
                ShotSolution direct = new ShotSolution(angle, force, frame, frame, trace.hitX, trace.hitY, 1);
                if (best == null || direct.hitCount() > best.hitCount()) {
                    best = direct;
                }
                break;
            }
            if (trace.status == -1) {
                break;
            }

            accWx += wx;
            accWy += wy;
            accG += gravity;
            if (Math.abs(accWx) >= 100) {
                vx += accWx / 100;
                accWx %= 100;
            }
            if (Math.abs(accWy) >= 100) {
                vy += accWy / 100;
                accWy %= 100;
            }
            if (Math.abs(accG) >= 100) {
                vy += accG / 100;
                accG %= 100;
            }

            // Thử tách 3 viên tại frame hiện tại và giữ lại frame cho nhiều tia trúng nhất
            SimResult split = simulateChildren(preX, preY, angle, totalForce, request, frame, trace.minDistSq);
            if (split.hit()) {
                ShotSolution candidate = new ShotSolution(
                        angle, force, frame, split.frames(), split.hitX(), split.hitY(), split.hitCount());
                if (best == null || candidate.hitCount() > best.hitCount()) {
                    best = candidate;
                    if (best.hitCount() >= maxHits()) {
                        return best;
                    }
                }
            }

            x = nx;
            y = ny;

            if (wy >= 0 && vy > 0 && y > request.targetY() + request.targetHalfH() + 40) {
                break;
            }
        }

        return best;
    }

    private static SimResult simulateChildren(
            int lastX, int lastY,
            int angle, int force,
            AimRequest request, int parentFrame, int parentMinDistSq) {

        int dx = request.shooterX() - lastX;
        int dy = request.shooterY() - lastY;
        int centerArg = angle + Utils.normalizeAngle360(Utils.getArg(dx, dy));
        if (angle < 90) {
            centerArg = 180 - centerArg;
        }

        int bestMinDistSq = parentMinDistSq;
        int hitCount = 0;
        int firstHitFrames = parentFrame;
        int firstHitX = lastX;
        int firstHitY = lastY;

        for (int i = 0; i < CHILD_ANGLE_OFFSETS.length; i++) {
            int childArg = centerArg + CHILD_ANGLE_OFFSETS[i];
            SimResult child = simulateChild(lastX, lastY, childArg, force, request, parentFrame);
            if (child.hit()) {
                hitCount++;
                if (hitCount == 1) {
                    firstHitFrames = child.frames();
                    firstHitX = child.hitX();
                    firstHitY = child.hitY();
                }
            }
            if (child.minDistSq() < bestMinDistSq) {
                bestMinDistSq = child.minDistSq();
            }
            // Viên giữa (i == 0) trượt quá xa -> 2 viên ±15° gần như không thể trúng, cắt tỉa luôn
            if (i == 0 && !child.hit() && child.minDistSq() > SIDE_RAY_PRUNE_DIST_SQ) {
                break;
            }
        }

        if (hitCount > 0) {
            return new SimResult(true, false, firstHitFrames, firstHitX, firstHitY, 0, hitCount);
        }
        return new SimResult(false, false, parentFrame, lastX, lastY, bestMinDistSq, 0);
    }

    private static SimResult simulateChild(
            int lastX, int lastY, int arg, int force, AimRequest request, int parentFrame) {

        int cos = Utils.cos(arg);
        int sin = Utils.sin(arg);

        int x = lastX + (20 * cos >> 10);
        int y = lastY - 12 - (20 * sin >> 10);
        int vx = (force * cos) >> 11;
        int vy = -((force * sin) >> 11);

        int wx = request.windX() * CHILD_WIND_PERCENT / 100;
        int wy = request.windY() * CHILD_WIND_PERCENT / 100;

        int accWx = 0;
        int accWy = 0;
        int accG = 0;

        SegmentTracer.TraceState trace = new SegmentTracer.TraceState();
        int mapWidth = request.mapWidth();
        int mapHeight = request.mapHeight();

        for (int f = 1; f <= HARD_FRAME_LIMIT; f++) {
            if (Bullet.isOutOfBounds((byte) 17, x, y, mapWidth, mapHeight)) {
                break;
            }

            int nx = x + vx;
            int ny = y + vy;

            SegmentTracer.trace(x, y, nx, ny, request, trace);
            if (trace.status == 1) {
                return new SimResult(true, false, parentFrame + f, trace.hitX, trace.hitY, 0);
            }
            if (trace.status == -1) {
                return new SimResult(false, true, parentFrame + f, trace.hitX, trace.hitY, trace.minDistSq);
            }

            accWx += wx;
            accWy += wy;
            accG += CHILD_GRAVITY;
            if (Math.abs(accWx) >= 100) {
                vx += accWx / 100;
                accWx %= 100;
            }
            if (Math.abs(accWy) >= 100) {
                vy += accWy / 100;
                accWy %= 100;
            }
            if (Math.abs(accG) >= 100) {
                vy += accG / 100;
                accG %= 100;
            }

            x = nx;
            y = ny;

            if (wy >= 0 && vy > 0 && y > request.targetY() + request.targetHalfH() + 40) {
                break;
            }
        }

        return new SimResult(false, false, parentFrame + HARD_FRAME_LIMIT, x, y, trace.minDistSq);
    }
}
