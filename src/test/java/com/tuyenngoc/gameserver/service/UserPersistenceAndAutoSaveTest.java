package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.service.UserAutoSaveService;
import com.tuyenngoc.gameserver.service.UserPersistenceService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class UserPersistenceAndAutoSaveTest {

    private User newLoggedInUser(int userId) {
        User user = new User(null, null);
        user.setUserId(userId);
        user.setLogged(true);
        user.resetDirtyState();
        return user;
    }

    @Test
    void dirtyVersionPreservesMutationsHappeningDuringSave() {
        User user = newLoggedInUser(1);
        assertFalse(user.isDirty());

        user.updateXu(500);
        assertTrue(user.isDirty());
        long versionBeforeSave = user.getMutationVersion();

        // Simulate another mutation arriving while DB save of versionBeforeSave is in flight
        user.updateLuong(10);
        assertTrue(user.getMutationVersion() > versionBeforeSave);

        // Completing the earlier save must NOT clear dirty because a newer mutation exists
        user.markSaved(versionBeforeSave);
        assertTrue(user.isDirty(), "Newer mutation during save must keep user dirty");

        // Saving the latest version clears dirty
        user.markSaved(user.getMutationVersion());
        assertFalse(user.isDirty());
    }

    @Test
    void botUsersNeverBecomeDirty() {
        User bot = new User(null, null);
        bot.setBot(true);
        bot.setLogged(true);
        bot.updateXu(1000);
        bot.markDirty();
        assertFalse(bot.isDirty());
    }

    @Test
    void currencyUpdatesDoNotOverflow32BitInt() {
        User user = newLoggedInUser(2);
        user.setXu(GameConstants.MAX_XU - 10);
        user.updateXu(1_000_000_000);
        assertEquals(GameConstants.MAX_XU, user.getXu(), "Xu must clamp to MAX_XU without 32-bit int overflow");

        user.setLuong(GameConstants.MAX_LUONG - 10);
        user.updateLuong(1_000_000_000);
        assertEquals(GameConstants.MAX_LUONG, user.getLuong(), "Luong must clamp to MAX_LUONG without 32-bit int overflow");

        user.setCup(GameConstants.MAX_CUP - 10);
        user.updateCup(1_000_000_000);
        assertEquals(GameConstants.MAX_CUP, user.getCup(), "Cup must clamp to MAX_CUP without 32-bit int overflow");
    }

    @Test
    void autoSavePersistsOnlyDirtyLoggedInRealUsersAndSurvivesFailures() {
        User idleUser = newLoggedInUser(10);
        User dirtyUser = newLoggedInUser(11);
        dirtyUser.updateXu(250);

        User failingUser = newLoggedInUser(12);
        failingUser.updateLuong(5);

        User loggedOutDirtyUser = newLoggedInUser(13);
        loggedOutDirtyUser.updateXu(100);
        loggedOutDirtyUser.setLogged(false);

        User botUser = new User(null, null);
        botUser.setUserId(14);
        botUser.setBot(true);
        botUser.setLogged(true);

        List<User> allUsers = List.of(idleUser, dirtyUser, failingUser, loggedOutDirtyUser, botUser);

        List<Integer> savedUserIds = new ArrayList<>();
        AtomicBoolean failUser12 = new AtomicBoolean(true);
        AtomicInteger saveAttempts = new AtomicInteger(0);

        UserPersistenceService persistenceService = new UserPersistenceService(null, null, null) {
            @Override
            public boolean saveUser(User user) {
                saveAttempts.incrementAndGet();
                if (user.getUserId() == 12 && failUser12.get()) {
                    throw new RuntimeException("Simulated transient DB error");
                }
                long v = user.getMutationVersion();
                savedUserIds.add(user.getUserId());
                user.markSaved(v);
                return true;
            }
        };

        UserAutoSaveService autoSaveService = new UserAutoSaveService(() -> allUsers, persistenceService);
        try {
            // Cycle 1: user 11 saved, user 12 throws (remains dirty), idle/loggedOut/bot skipped
            int savedFirstCycle = autoSaveService.saveDirtyUsers();
            assertEquals(1, savedFirstCycle);
            assertEquals(List.of(11), savedUserIds);
            assertFalse(dirtyUser.isDirty());
            assertTrue(failingUser.isDirty(), "Failed user must remain dirty for retry");
            assertEquals(2, saveAttempts.get(), "Only dirtyUser(11) and failingUser(12) should be attempted");

            // Cycle 2: DB recovers -> user 12 is retried and saved, user 11 is skipped (clean)
            failUser12.set(false);
            int savedSecondCycle = autoSaveService.saveDirtyUsers();
            assertEquals(1, savedSecondCycle);
            assertEquals(List.of(11, 12), savedUserIds);
            assertFalse(failingUser.isDirty());

            // Cycle 3: all clean -> 0 saves
            assertEquals(0, autoSaveService.saveDirtyUsers());
        } finally {
            autoSaveService.shutdown();
        }
    }
}
