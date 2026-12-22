package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.util.Utils;

/**
 * Bộ mô phỏng quỹ đạo parabol rời rạc từng frame, khớp 100% với
 * {@link Bullet#update()} và
 * {@link BulletManager#getCollisionPoint}.
 */
public final class ParabolicSimulator implements TrajectorySimulator {

    public static final ParabolicSimulator INSTANCE = new ParabolicSimulator();
    private static final int HARD_FRAME_LIMIT = 600;

    private ParabolicSimulator() {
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
        boolean isMaxY = false;
        int peakY = y;

        SegmentTracer.TraceState trace = new SegmentTracer.TraceState();
        int mapWidth = request.mapWidth();
        int mapHeight = request.mapHeight();

        for (int frame = 1; frame <= HARD_FRAME_LIMIT; frame++) {
            if (Bullet.isOutOfBounds((byte) 0, x, y, mapWidth, mapHeight)) {
                break;
            }

            int nx = x + vx;
            int ny = y + vy;

            SegmentTracer.trace(x, y, nx, ny, request, trace);
            if (trace.status == 1) {
                int dropHeight = isMaxY ? Math.max(0, trace.hitY - peakY) : 0;
                return new SimResult(true, false, frame, trace.hitX, trace.hitY, 0, 1, dropHeight);
            }
            if (trace.status == -1) {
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
            // Ghi nhận đỉnh quỹ đạo giống Bullet.update() để tính độ cao rơi siêu cao
            if (vy > 0 && !isMaxY) {
                isMaxY = true;
                peakY = ny;
            }

            // Cắt tỉa sớm: ra khỏi biên map hoặc đang rơi xuống và đã vượt quá mục tiêu
            if (Bullet.isOutOfBounds((byte) 0, nx, ny, mapWidth, mapHeight)) {
                break;
            }
            if (wy >= 0 && vy > 0 && ny > request.targetY() + request.targetHalfH() + 40) {
                break;
            }

            x = nx;
            y = ny;
        }

        return new SimResult(false, false, HARD_FRAME_LIMIT, x, y, trace.minDistSq);
    }
}
