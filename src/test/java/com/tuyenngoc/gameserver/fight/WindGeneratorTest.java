package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.WindGenerator;
import com.tuyenngoc.gameserver.fight.WindGenerator.Wind;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class WindGeneratorTest {

    private static final int ROLLS = 20_000;

    @Test
    void windStaysInsideEachCharacterEnvelope() {
        WindGenerator generator = new WindGenerator(new Random(1));
        for (int characterId = 0; characterId < 10; characterId++) {
            WindGenerator.WindLimit limit = WindGenerator.limitFor(characterId);
            int maxY = Math.round(limit.maxMagnitude() * limit.verticalPercent() / 100f);
            for (int i = 0; i < ROLLS; i++) {
                Wind wind = generator.roll(characterId);
                assertTrue(Math.abs(wind.x()) <= limit.maxMagnitude(), "characterId=" + characterId + " " + wind);
                assertTrue(Math.abs(wind.y()) <= maxY, "characterId=" + characterId + " " + wind);
            }
        }
    }

    @Test
    void sensitiveCharactersGetLowerCaps() {
        assertEquals(30, WindGenerator.limitFor(0).maxMagnitude());   // Gunner
        assertEquals(60, WindGenerator.limitFor(2).maxMagnitude());   // Electician
        assertEquals(70, WindGenerator.limitFor(1).maxMagnitude());   // Aka
        assertEquals(70, WindGenerator.limitFor(14).maxMagnitude());  // boss / id lạ dùng mặc định
    }

    @Test
    void magentaKeepsItsOldVerticalCeiling() {
        WindGenerator generator = new WindGenerator(new Random(2));
        int maxAbsY = 0;
        for (int i = 0; i < ROLLS; i++) {
            maxAbsY = Math.max(maxAbsY, Math.abs(generator.roll(9).y()));
        }
        assertTrue(maxAbsY <= 25, "maxAbsY=" + maxAbsY);
    }

    @Test
    void strongWindReachesNearTheCap() {
        WindGenerator generator = new WindGenerator(new Random(3));
        int maxAbsX = 0;
        for (int i = 0; i < ROLLS; i++) {
            maxAbsX = Math.max(maxAbsX, Math.abs(generator.roll(1).x()));
        }
        assertTrue(maxAbsX >= 67, "maxAbsX=" + maxAbsX);
    }

    @Test
    void distributionFavoursLightWind() {
        WindGenerator generator = new WindGenerator(new Random(4));
        int calm = 0;
        int strong = 0;
        for (int i = 0; i < ROLLS; i++) {
            Wind wind = generator.roll(1);
            double magnitudeRatio = Math.hypot(wind.x(), wind.y() * 2.0) / 70.0;
            if (wind.isCalm()) {
                calm++;
            } else if (magnitudeRatio > 0.66) {
                strong++;
            }
        }
        assertEquals(0.20, calm / (double) ROLLS, 0.02);
        assertEquals(0.10, strong / (double) ROLLS, 0.03);
    }
}
