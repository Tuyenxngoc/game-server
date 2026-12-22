package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.BulletManager;

/**
 * Helper dùng chung trong package {@code aim} để dò va chạm từng pixel trên đoạn (x1, y1) -> (x2, y2)
 * bằng thuật toán Bresenham khớp với {@link BulletManager#getCollisionPoint}.
 */
final class SegmentTracer {

    private SegmentTracer() {
    }

    /**
     * Kết quả quét 1 đoạn chuyển động:
     * - {@code status == 1}: trúng mục tiêu tại (hitX, hitY)
     * - {@code status == -1}: bị địa hình chặn tại (hitX, hitY)
     * - {@code status == 0}: không va chạm, cập nhật {@code minDistSq}
     */
    static final class TraceState {
        int status;
        int hitX;
        int hitY;
        int minDistSq = Integer.MAX_VALUE;
    }

    static void trace(int x1, int y1, int x2, int y2, AimRequest request, TraceState state) {
        int dx = x2 - x1;
        int dy = y2 - y1;
        int stepX = Integer.compare(dx, 0);
        int stepY = Integer.compare(dy, 0);
        int absDx = Math.abs(dx);
        int absDy = Math.abs(dy);

        int k1;
        int k2;
        int stepX2 = stepX;
        int stepY2 = stepY;
        if (absDx > absDy) {
            k1 = absDx;
            k2 = absDy;
            stepY2 = 0;
        } else {
            k1 = absDy;
            k2 = absDx;
            stepX2 = 0;
        }

        int targetX = request.targetX();
        int targetY = request.targetY();
        int targetHalfW = request.targetHalfW();
        int targetHalfH = request.targetHalfH();
        TerrainCollider collider = request.collider();
        boolean pierceTerrain = request.pierceTerrain();

        int err = k1 >> 1;
        int px = x1;
        int py = y1;
        for (int i = 0; i <= k1; i++) {
            // Kiểm tra địa hình TRƯỚC mục tiêu để khớp đúng thứ tự của BulletManager.getCollisionPoint
            if (!pierceTerrain && collider != null && collider.isBlocked(px, py)) {
                state.status = -1;
                state.hitX = px;
                state.hitY = py;
                return;
            }

            int distX = px - targetX;
            int distY = py - targetY;
            int distSq = distX * distX + distY * distY;
            if (distSq < state.minDistSq) {
                state.minDistSq = distSq;
            }

            if (Math.abs(distX) <= targetHalfW && Math.abs(distY) <= targetHalfH) {
                state.status = 1;
                state.hitX = px;
                state.hitY = py;
                state.minDistSq = 0;
                return;
            }

            err += k2;
            if (err >= k1) {
                err -= k1;
                px += stepX;
                py += stepY;
            } else {
                px += stepX2;
                py += stepY2;
            }
        }

        state.status = 0;
    }
}
