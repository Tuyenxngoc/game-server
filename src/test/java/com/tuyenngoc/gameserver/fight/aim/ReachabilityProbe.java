package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.aim.AimRequest;
import com.tuyenngoc.gameserver.fight.aim.BulletProfile;
import com.tuyenngoc.gameserver.fight.aim.TrajectorySimulator;

/**
 * Test helper: tells whether some (angle, force) lands on the target, stopping at the first hit.
 *
 * <p>Single-stage bullets only; two-stage simulators (Chicky, Apache) would also need a {@code force2} sweep.
 */
final class ReachabilityProbe {

    private static final int ANGLE_STEP = 2;

    private ReachabilityProbe() {
    }

    static boolean canReach(AimRequest request, BulletProfile profile) {
        TrajectorySimulator simulator = profile.simulator();
        // Quét cả nửa mặt phẳng trên, kể cả bắn ngược hướng: boomerang Tazran và gió xuôi cực mạnh cần góc này.
        for (int angle = 0; angle <= 180; angle += ANGLE_STEP) {
            for (int force = request.minForce(); force <= request.maxForce(); force++) {
                if (simulator.simulate(request, profile, angle, force, 0).hit()) {
                    return true;
                }
            }
        }
        return false;
    }
}
