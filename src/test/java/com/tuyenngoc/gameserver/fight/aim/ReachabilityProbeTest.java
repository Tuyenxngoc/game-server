package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.WindGenerator;
import com.tuyenngoc.gameserver.fight.WindGenerator.Wind;
import com.tuyenngoc.gameserver.fight.aim.AimRequest;
import com.tuyenngoc.gameserver.fight.aim.BulletProfile;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ReachabilityProbeTest {

    private static final int SHOOTER_X = 1500;
    private static final int GROUND_Y = 1500;

    private static boolean canReach(int characterId, int distance, int windX, int windY) {
        AimRequest request = AimRequest.builder()
                .shooter(SHOOTER_X, GROUND_Y)
                .target(SHOOTER_X + distance, GROUND_Y - 12, 12, 12)
                .wind(windX, windY)
                .terrain(null, true)
                .mapSize(4000, 2000)
                .build();
        return ReachabilityProbe.canReach(request, BulletProfile.forCharacter(characterId, false));
    }

    @Test
    void gunnerReachesMidRangeWithoutWind() {
        assertTrue(canReach(0, 600, 0, 0));
    }

    @Test
    void gunnerFallsShortAgainstTheOldWorstWind() {
        // Gió cũ ±70 mỗi trục: ngược 70 + đè 70 chỉ còn khoảng 460px tầm bắn
        assertFalse(canReach(0, 600, -70, 70));
    }

    @Test
    void nothingReachesBeyondItsCalmRange() {
        assertFalse(canReach(0, 1500, 0, 0));
    }

    @Test
    void tazranBoomerangCoversTheWholeMap() {
        assertTrue(canReach(7, 1500, -70, 35));
    }

    @Test
    void newWindKeepsEveryParabolicCharacterAbove750pxOnFlatGround() {
        WindGenerator generator = new WindGenerator(new Random(42));
        for (int characterId : new int[]{0, 1, 2, 3, 4, 5}) {
            for (int i = 0; i < 300; i++) {
                Wind wind = generator.roll(characterId);
                assertTrue(canReach(characterId, 750, wind.x(), wind.y()),
                        "characterId=" + characterId + " " + wind);
            }
        }
    }
}
