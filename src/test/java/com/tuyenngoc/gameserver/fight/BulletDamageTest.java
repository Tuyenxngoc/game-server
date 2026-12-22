package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.BulletDamage;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BulletDamageTest {

    @Test
    void doubleShotRoundsHalfUp() {
        assertEquals(47, BulletDamage.GRANOS.doubleShotDamage());
        assertEquals(109, BulletDamage.AKA.doubleShotDamage());
        assertEquals(113, BulletDamage.CHICKY.doubleShotDamage());
        assertEquals(308, BulletDamage.MAGENTA.doubleShotDamage());
    }

    @Test
    void powTakesPrecedence() {
        assertEquals(800, BulletDamage.GUNNER.damage(true, true));
        assertEquals(210, BulletDamage.GUNNER.damage(false, true));
        assertEquals(280, BulletDamage.GUNNER.damage(false, false));
    }

    @Test
    void fixedEntriesIgnorePowAndDoubleShot() {
        assertEquals(600, BulletDamage.ITEM_B52.damage(true, true));
        assertEquals(600, BulletDamage.ITEM_B52.doubleShotDamage());
        assertEquals(1500, BulletDamage.ITEM_SUICIDE.damage());
    }
}
