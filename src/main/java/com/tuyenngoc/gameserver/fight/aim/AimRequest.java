package com.tuyenngoc.gameserver.fight.aim;

/**
 * Đầu vào cho {@link AimSolver}, gom toàn bộ thông tin bắn, mục tiêu, gió, bản đồ và giới hạn lực.
 */
public record AimRequest(
        int shooterX,
        int shooterY,
        int targetX,
        int targetY,
        int targetHalfW,
        int targetHalfH,
        int windX,
        int windY,
        TerrainCollider collider,
        boolean pierceTerrain,
        int mapWidth,
        int mapHeight,
        int minForce,
        int maxForce,
        int minAngle) {

    public static final int DEFAULT_MIN_FORCE = 1;
    public static final int DEFAULT_MAX_FORCE = 30;
    public static final int DEFAULT_MIN_ANGLE = -45;

    public AimRequest {
        targetHalfW = Math.max(1, targetHalfW);
        targetHalfH = Math.max(1, targetHalfH);
        minForce = Math.max(DEFAULT_MIN_FORCE, Math.min(minForce, DEFAULT_MAX_FORCE));
        maxForce = Math.max(minForce, Math.min(maxForce, DEFAULT_MAX_FORCE));
        minAngle = Math.max(-89, Math.min(minAngle, 89));
    }

    /**
     * Checks whether {@code angle} (in degrees, either facing right or left) respects {@link #minAngle}.
     */
    public boolean isAngleAllowed(int angle) {
        int a = ((angle % 360) + 360) % 360;
        int elevation;
        if (a <= 90) {
            elevation = a;
        } else if (a <= 270) {
            elevation = 180 - a;
        } else {
            elevation = a - 360;
        }
        return elevation >= minAngle && elevation <= 90;
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private int shooterX;
        private int shooterY;
        private int targetX;
        private int targetY;
        private int targetHalfW = 12;
        private int targetHalfH = 12;
        private int windX;
        private int windY;
        private TerrainCollider collider;
        private boolean pierceTerrain;
        private int mapWidth = 1200;
        private int mapHeight = 600;
        private int minForce = DEFAULT_MIN_FORCE;
        private int maxForce = DEFAULT_MAX_FORCE;
        private int minAngle = DEFAULT_MIN_ANGLE;

        public Builder shooter(int x, int y) {
            this.shooterX = x;
            this.shooterY = y;
            return this;
        }

        public Builder target(int x, int y, int halfW, int halfH) {
            this.targetX = x;
            this.targetY = y;
            this.targetHalfW = halfW;
            this.targetHalfH = halfH;
            return this;
        }

        public Builder wind(int windX, int windY) {
            this.windX = windX;
            this.windY = windY;
            return this;
        }

        public Builder terrain(TerrainCollider collider, boolean pierceTerrain) {
            this.collider = collider;
            this.pierceTerrain = pierceTerrain;
            return this;
        }

        public Builder mapSize(int width, int height) {
            this.mapWidth = width;
            this.mapHeight = height;
            return this;
        }

        public Builder forceRange(int minForce, int maxForce) {
            this.minForce = minForce;
            this.maxForce = maxForce;
            return this;
        }

        public Builder minAngle(int minAngle) {
            this.minAngle = minAngle;
            return this;
        }

        public AimRequest build() {
            return new AimRequest(
                    shooterX, shooterY,
                    targetX, targetY,
                    targetHalfW, targetHalfH,
                    windX, windY,
                    collider, pierceTerrain,
                    mapWidth, mapHeight,
                    minForce, maxForce,
                    minAngle
            );
        }
    }
}
