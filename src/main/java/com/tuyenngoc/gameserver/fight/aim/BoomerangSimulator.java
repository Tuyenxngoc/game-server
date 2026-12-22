package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.bullet.TazranBullet;
import com.tuyenngoc.gameserver.util.Utils;

/**
 * Bộ mô phỏng đạn boomerang của Tazran ({@link TazranBullet}).
 *
 * <p>Sau khi đạt đỉnh quỹ đạo ({@code vy > 0}), ở frame kế tiếp {@code vx} đổi hướng 1 đơn vị
 * và từ các frame sau đó đổi hướng 2 đơn vị mỗi frame.
 */
public final class BoomerangSimulator implements TrajectorySimulator {

    public static final BoomerangSimulator INSTANCE = new BoomerangSimulator();
    private static final int HARD_FRAME_LIMIT = 600;

    private BoomerangSimulator() {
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

        boolean isLeft = (vx <= 0);
        boolean isMaxY = false;
        int turnState = -1;

        SegmentTracer.TraceState trace = new SegmentTracer.TraceState();
        int mapWidth = request.mapWidth();
        int mapHeight = request.mapHeight();

        for (int frame = 1; frame <= HARD_FRAME_LIMIT; frame++) {
            if (Bullet.isOutOfBounds((byte) 21, x, y, mapWidth, mapHeight)) {
                break;
            }

            int nx = x + vx;
            int ny = y + vy;

            SegmentTracer.trace(x, y, nx, ny, request, trace);
            if (trace.status == 1) {
                return new SimResult(true, false, frame, trace.hitX, trace.hitY, 0);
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

            if (vy > 0 && !isMaxY) {
                isMaxY = true;
            }

            // Logic quay đầu của TazranBullet.update()
            if (turnState == 0) {
                vx += isLeft ? 1 : -1;
                turnState = 1;
            } else if (turnState == 1) {
                vx += isLeft ? 2 : -2;
            } else if (isMaxY) {
                turnState = 0;
            }

            x = nx;
            y = ny;

            if (wy >= 0 && vy > 0 && y > request.targetY() + request.targetHalfH() + 40) {
                break;
            }
        }

        return new SimResult(false, false, HARD_FRAME_LIMIT, x, y, trace.minDistSq);
    }
}
