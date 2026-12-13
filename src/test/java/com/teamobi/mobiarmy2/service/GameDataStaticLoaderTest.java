package com.teamobi.mobiarmy2.service;

import com.teamobi.mobiarmy2.server.CaptionManager;
import com.teamobi.mobiarmy2.server.ClanXpManager;
import com.teamobi.mobiarmy2.server.PaymentManager;
import com.teamobi.mobiarmy2.server.UserXpManager;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GameDataStaticLoaderTest {

    @Test
    void staticManagersAreInitializedCorrectly() {
        assertEquals(3, PaymentManager.PAYMENT_MAP.size());
        assertNotNull(PaymentManager.PAYMENT_MAP.get("-10000"));
        assertNotNull(PaymentManager.PAYMENT_MAP.get("112"));
        assertNotNull(PaymentManager.PAYMENT_MAP.get("113"));

        assertEquals(33, CaptionManager.CAPTIONS.size());
        assertEquals("Trứng gà", CaptionManager.CAPTIONS.get(0).getCaption());
        assertEquals("...", CaptionManager.CAPTIONS.get(32).getCaption());

        assertEquals(255, UserXpManager.LEVEL_XP_REQUIRED_LIST.size());
        assertEquals(127, ClanXpManager.LEVEL_XP_REQUIRED_LIST.size());
        assertEquals(0, UserXpManager.LEVEL_XP_REQUIRED_LIST.get(0).getXp());
        assertEquals(1000, UserXpManager.LEVEL_XP_REQUIRED_LIST.get(1).getXp());
        assertEquals(8_001_000, UserXpManager.LEVEL_XP_REQUIRED_LIST.get(126).getXp());
        assertEquals(8_100_000, UserXpManager.LEVEL_XP_REQUIRED_LIST.get(127).getXp());
        assertEquals(1_500_000_000, UserXpManager.getMaxXp());
        assertEquals(50_000, ClanXpManager.LEVEL_XP_REQUIRED_LIST.get(1).getXp());
        assertEquals(400_050_000, ClanXpManager.getMaxXp());

        for (int i = 1; i < UserXpManager.LEVEL_XP_REQUIRED_LIST.size(); i++) {
            assertEquals(i + 1, UserXpManager.LEVEL_XP_REQUIRED_LIST.get(i).getLevel());
            assertTrue(UserXpManager.LEVEL_XP_REQUIRED_LIST.get(i).getXp()
                    > UserXpManager.LEVEL_XP_REQUIRED_LIST.get(i - 1).getXp());
        }
        for (int i = 1; i < ClanXpManager.LEVEL_XP_REQUIRED_LIST.size(); i++) {
            assertEquals(i + 1, ClanXpManager.LEVEL_XP_REQUIRED_LIST.get(i).getLevel());
            assertTrue(ClanXpManager.LEVEL_XP_REQUIRED_LIST.get(i).getXp()
                    > ClanXpManager.LEVEL_XP_REQUIRED_LIST.get(i - 1).getXp());
        }
    }
}
