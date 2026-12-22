package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.bullet.MagentaBulletNew;
import com.tuyenngoc.gameserver.util.Utils;

/**
 * Bộ mô phỏng đạn Magenta ({@link MagentaBulletNew}).
 *
 * <p>Giai đoạn 1 bay parabol; ngay khi đạt đỉnh ({@code vy >= 0}), đạn chiếu tia laser thẳng
 * theo hướng vector từ điểm xuất phát tới đỉnh với độ lớn {@code totalForce}.
 */
public final class MagentaSimulator implements TrajectorySimulator {

    public static final MagentaSimulator INSTANCE = new MagentaSimulator();
    private static final int HARD_FRAME_LIMIT = 600;
    private static final int MAX_LASER_STEPS = 300;

    private MagentaSimulator() {
    }

    @Override
    public SimResult simulate(AimRequest request, BulletProfile profile, int angle, int force, int force2) {
        int totalForce = force + profile.forceBonus();
        int cos = Utils.cos(angle);
        int sin = Utils.sin(angle);

        int x = request.shooterX() + (profile.startRadius() * cos >> 10) + profile.startOffsetX();
        int y = request.shooterY() - 12 - (profile.startRadius() * sin >> 10) + profile.startOffsetY();
        int firstX = x;
        int firstY = y;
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
            if (Bullet.isOutOfBounds((byte) 49, x, y, mapWidth, mapHeight)) {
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

            x = nx;
            y = ny;

            // Đạt đỉnh -> chiếu tia laser giống MagentaBulletNew.update()
            if (vy >= 0) {
                int deltaX = x - firstX;
                int deltaY = y - firstY;
                int arg = Utils.getArg(deltaX, deltaY);
                int stepDx = (totalForce * Utils.cos(arg)) >> 10;
                int stepDy = (totalForce * Utils.sin(arg)) >> 10;

                if (stepDx == 0 && stepDy == 0) {
                    return new SimResult(false, false, frame, x, y, trace.minDistSq);
                }

                int laserX = x;
                int laserY = y;
                for (int s = 0; s < MAX_LASER_STEPS; s++) {
                    if (laserX < -100 || laserX > mapWidth + 100 || laserY > mapHeight + 100 || laserY < -1000) {
                        break;
                    }
                    int nextLaserX = laserX + stepDx;
                    int nextLaserY = laserY - stepDy;

                    SegmentTracer.trace(laserX, laserY, nextLaserX, nextLaserY, request, trace);
                    if (trace.status == 1) {
                        return new SimResult(true, false, frame + 1, trace.hitX, trace.hitY, 0);
                    }
                    if (trace.status == -1) {
                        return new SimResult(false, true, frame + 1, trace.hitX, trace.hitY, trace.minDistSq);
                    }

                    laserX = nextLaserX;
                    laserY = nextLaserY;
                }
                return new SimResult(false, false, frame + 1, laserX, laserY, trace.minDistSq);
            }
        }

        return new SimResult(false, false, HARD_FRAME_LIMIT, x, y, trace.minDistSq);
    }
}
