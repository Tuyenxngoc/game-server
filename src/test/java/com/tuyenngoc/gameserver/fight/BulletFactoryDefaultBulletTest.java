package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.BulletFactory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BulletFactoryDefaultBulletTest {

    @Test
    void playableCharactersHaveTheirOwnBullet() {
        int[] expected = {0, 1, 2, 9, 10, 11, 19, 21, 17, 49};
        for (int characterId = 0; characterId < expected.length; characterId++) {
            assertEquals(expected[characterId], BulletFactory.getDefaultBulletId(characterId),
                    "characterId=" + characterId);
        }
    }

    @Test
    void bossesAndUnknownIdsHaveNoDefaultBullet() {
        for (int characterId : new int[]{-1, 10, 11, 13, 14, 15, 16, 17, 22, 26, 100}) {
            assertEquals(-1, BulletFactory.getDefaultBulletId(characterId), "characterId=" + characterId);
        }
    }
}
