package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.bullet.ChickyBullet;
import com.tuyenngoc.gameserver.fight.bullet.ChickyTrung;
import com.tuyenngoc.gameserver.util.Utils;

/**
 * Bộ mô phỏng đạn 2 lực của Chicky ({@link ChickyBullet}
 * + {@link ChickyTrung}).
 *
 * <p>Đạn mẹ bay theo parabol ({@code wind=20, g=50}). Tại frame {@code == force2},
 * thả trứng xuất phát tại {@code (x, y + 8)} với vận tốc ban đầu {@code (0, 0)} và
 * thông số {@code wind=10, g=30}.
 */
public final class ChickySimulator implements TwoStageSimulator {

    public static final ChickySimulator INSTANCE = new ChickySimulator();
    private static final int HARD_FRAME_LIMIT = 600;
    private static final int EGG_WIND_PERCENT = 10;
    private static final int EGG_GRAVITY = 30;
    private static final int EGG_START_OFFSET_Y = 8;

    private ChickySimulator() {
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
            if (Bullet.isOutOfBounds((byte) 19, x, y, mapWidth, mapHeight)) {
                break;
            }

            int nx = x + vx;
            int ny = y + vy;

            SegmentTracer.trace(x, y, nx, ny, request, trace);
            if (trace.status == 1) {
                return new SimResult(true, false, frame, trace.hitX, trace.hitY, 0);
            }
            if (trace.status == -1) {
                if (frame == force2) {
                    SimResult egg = simulateEgg(trace.hitX, trace.hitY + EGG_START_OFFSET_Y, request, frame);
                    if (egg.hit()) {
                        return egg;
                    }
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

            x = nx;
            y = ny;

            if (force2 >= MIN_FORCE2 && frame == force2) {
                SimResult egg = simulateEgg(x, y + EGG_START_OFFSET_Y, request, frame);
                if (egg.hit()) {
                    return egg;
                }
                if (egg.minDistSq() < trace.minDistSq) {
                    trace.minDistSq = egg.minDistSq();
                }
            }

            if (wy >= 0 && vy > 0 && y > request.targetY() + request.targetHalfH() + 40
                    && (force2 < MIN_FORCE2 || frame >= force2)) {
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
        int eggXBound = request.targetHalfW() + Math.abs(request.windX()) * 5 + 60;
        boolean upwardWind = request.windY() < 0;

        for (int frame = 1; frame <= MAX_FORCE2; frame++) {
            if (Bullet.isOutOfBounds((byte) 19, x, y, mapWidth, mapHeight)) {
                break;
            }

            int nx = x + vx;
            int ny = y + vy;

            SegmentTracer.trace(x, y, nx, ny, request, trace);
            if (trace.status == 1) {
                // Đạn mẹ trúng trực tiếp mục tiêu (đặt force2 = frame để thả thêm trứng ngay tại đó)
                return new ShotSolution(angle, force, frame, frame, trace.hitX, trace.hitY);
            }
            if (trace.status == -1) {
                return null;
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

            x = nx;
            y = ny;

            // Lọc nhanh: chỉ thả trứng khi đạn mẹ ở phía trên và đủ gần theo trục X
            if ((upwardWind || y <= request.targetY() + request.targetHalfH())
                    && Math.abs(x - request.targetX()) <= eggXBound) {
                SimResult egg = simulateEgg(x, y + EGG_START_OFFSET_Y, request, frame);
                if (egg.hit()) {
                    return new ShotSolution(angle, force, frame, egg.frames(), egg.hitX(), egg.hitY());
                }
            }
        }

        return null;
    }

    private static SimResult simulateEgg(int startX, int startY, AimRequest request, int parentFrame) {
        int x = startX;
        int y = startY;
        int vx = 0;
        int vy = 0;

        int wx = request.windX() * EGG_WIND_PERCENT / 100;
        int wy = request.windY() * EGG_WIND_PERCENT / 100;

        int accWx = 0;
        int accWy = 0;
        int accG = 0;

        SegmentTracer.TraceState trace = new SegmentTracer.TraceState();
        int mapWidth = request.mapWidth();
        int mapHeight = request.mapHeight();

        for (int f = 1; f <= HARD_FRAME_LIMIT; f++) {
            if (Bullet.isOutOfBounds((byte) 20, x, y, mapWidth, mapHeight)) {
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
            accG += EGG_GRAVITY;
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
