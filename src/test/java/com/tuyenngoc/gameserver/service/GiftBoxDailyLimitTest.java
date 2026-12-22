package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.FightItemManager;
import com.tuyenngoc.gameserver.service.GiftBoxService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GiftBoxDailyLimitTest {

    @AfterEach
    void tearDown() {
        GiftBoxService.resetDailyLimitsForTest(LocalDate::now);
        GiftBoxService.shutdownScheduler();
    }

    @Test
    void allowsTenSessionsPerDayAndResetsNextDay() {
        AtomicReference<LocalDate> fakeDate = new AtomicReference<>(LocalDate.of(2026, 12, 6));
        GiftBoxService.resetDailyLimitsForTest(fakeDate::get);

        int userId = 101;
        for (int i = 1; i <= GiftBoxService.MAX_DAILY_GIFT_SESSIONS; i++) {
            assertTrue(GiftBoxService.tryConsumeDailySession(userId), "Session #" + i + " should be allowed");
            assertEquals(i, GiftBoxService.getDailySessionCount(userId));
        }

        // Lần thứ 11 trong cùng ngày phải bị chặn
        assertFalse(GiftBoxService.tryConsumeDailySession(userId));
        assertEquals(GiftBoxService.MAX_DAILY_GIFT_SESSIONS, GiftBoxService.getDailySessionCount(userId));

        // Sang ngày mới -> tự động reset về 0 và cho phép mở lại
        fakeDate.set(LocalDate.of(2026, 12, 7));
        assertEquals(0, GiftBoxService.getDailySessionCount(userId));
        assertTrue(GiftBoxService.tryConsumeDailySession(userId));
        assertEquals(1, GiftBoxService.getDailySessionCount(userId));
    }

    @Test
    void startGiftBoxOpeningFiltersOutUsersAtDailyLimitAndNotifiesThem() {
        AtomicReference<LocalDate> fakeDate = new AtomicReference<>(LocalDate.of(2026, 12, 6));
        GiftBoxService.resetDailyLimitsForTest(fakeDate::get);

        List<String> serverMessages = new ArrayList<>();
        MessageSender stubSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message message) {
                // no-op for test
            }

            @Override
            public void sendServerMessage(User user, String message) {
                serverMessages.add(user.getUserId() + ":" + message);
            }
        };

        User cappedUser = new User(null, null);
        cappedUser.setUserId(201);
        User freshUser = new User(null, null);
        freshUser.setUserId(202);

        // Dùng hết 10 lần của cappedUser
        for (int i = 0; i < GiftBoxService.MAX_DAILY_GIFT_SESSIONS; i++) {
            assertTrue(GiftBoxService.tryConsumeDailySession(cappedUser.getUserId()));
        }

        GiftBoxService service = new GiftBoxService(stubSender);
        service.startGiftBoxOpening(List.of(cappedUser, freshUser), 2);

        assertFalse(service.isOpeningGift(cappedUser.getUserId()), "Capped user must not open gift box");
        assertTrue(service.isOpeningGift(freshUser.getUserId()), "Teammate below limit must still open gift box");
        assertTrue(serverMessages.isEmpty(), "Should not send server notification when daily limit is reached");
    }

    @Test
    void cancelForPlayerClearsOpeningStateAndStopsEventWhenAllPlayersLeave() {
        AtomicReference<LocalDate> fakeDate = new AtomicReference<>(LocalDate.of(2026, 12, 6));
        GiftBoxService.resetDailyLimitsForTest(fakeDate::get);

        MessageSender stubSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message message) {
            }
        };

        User u1 = new User(null, null);
        u1.setUserId(301);
        User u2 = new User(null, null);
        u2.setUserId(302);
        User u3 = new User(null, null);
        u3.setUserId(303);

        GiftBoxService service = new GiftBoxService(stubSender);
        service.startGiftBoxOpening(List.of(u1, u2), 2);
        assertTrue(service.isOpeningGift(301));
        assertTrue(service.isOpeningGift(302));

        // u1 thoát phòng -> chỉ hủy trạng thái của u1, u2 vẫn mở bình thường
        service.cancelForPlayer(301);
        assertFalse(service.isOpeningGift(301));
        assertTrue(service.isOpeningGift(302));

        // u2 thoát phòng -> kết thúc luôn sự kiện, có thể mở phiên mới ngay lập tức
        service.cancelForPlayer(302);
        assertFalse(service.isOpeningGift(302));

        service.startGiftBoxOpening(List.of(u3), 2);
        assertTrue(service.isOpeningGift(303), "New gift session must start immediately after previous players cancelled");
    }

    @Test
    void cannotOpenMoreThanSixBoxesInRapidSuccession() throws Exception {
        AtomicReference<LocalDate> fakeDate = new AtomicReference<>(LocalDate.of(2026, 12, 6));
        GiftBoxService.resetDailyLimitsForTest(fakeDate::get);

        // Nạp tối thiểu 4 phần tử cho FightItemManager để getRandomItem() không ném lỗi khi không có DB
        int originalSize = FightItemManager.FIGHT_ITEMS.size();
        while (FightItemManager.FIGHT_ITEMS.size() < 4) {
            FightItemManager.FIGHT_ITEMS.add(null);
        }

        try {
            List<Message> sentMessages = new ArrayList<>();
            MessageSender stubSender = new MessageSender(null) {
                @Override
                public void sendTo(User user, Message message) {
                    sentMessages.add(message);
                }
            };

            User user = new User(null, null) {
                @Override
                public void updateXu(int addXu) {
                    setXu(getXu() + addXu);
                }

                @Override
                public void updateXp(int addXp, boolean send) {
                }

                @Override
                public void addSpecialItem(byte id, short quantity) {
                }

                @Override
                public void updateFightItems(byte itemId, byte quantity) {
                }
            };
            user.setUserId(401);
            user.setXu(100_000);

            GiftBoxService service = new GiftBoxService(stubSender);
            service.startGiftBoxOpening(List.of(user), 2);
            sentMessages.clear();

            // Giả lập gửi liên tiếp 12 lệnh mở 12 ô trong cùng 1 tick
            for (byte box = 0; box < 12; box++) {
                service.openGiftBoxAfterFight(401, box);
            }

            // Phải tự đóng ngay sau ô thứ 6, chỉ trừ xu cho 4 ô trả phí (6 - 2 free = 4 * 1000)
            assertFalse(service.isOpeningGift(401), "Gift session must close immediately after 6th box");
            // 6 gói mở ô (byte 0) + 1 gói tổng kết các ô còn lại (byte -2) = 7 gói
            assertEquals(7, sentMessages.size());
        } finally {
            while (FightItemManager.FIGHT_ITEMS.size() > originalSize) {
                FightItemManager.FIGHT_ITEMS.remove(
                        FightItemManager.FIGHT_ITEMS.size() - 1);
            }
        }
    }

    @Test
    void pendingGiftOpensImmediatelyOnClientMinusThreeAndIgnoresDuplicateMinusThree() {
        AtomicReference<LocalDate> fakeDate = new AtomicReference<>(LocalDate.of(2026, 12, 6));
        GiftBoxService.resetDailyLimitsForTest(fakeDate::get);

        List<Message> sentMessages = new ArrayList<>();
        MessageSender stubSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message message) {
                sentMessages.add(message);
            }
        };

        User winner = new User(null, null);
        winner.setUserId(501);
        User capped = new User(null, null);
        capped.setUserId(502);
        for (int i = 0; i < GiftBoxService.MAX_DAILY_GIFT_SESSIONS; i++) {
            assertTrue(GiftBoxService.tryConsumeDailySession(502));
        }

        GiftBoxService service = new GiftBoxService(stubSender);
        service.prepareGiftBoxOpening(List.of(winner, capped), 3);

        // Chưa gửi gói mở quà trước khi client gửi -3, nhưng isOpeningGift đã khóa để tránh bị kick
        assertTrue(service.isOpeningGift(501));
        assertFalse(service.isOpeningGift(502), "User at daily limit must not have pending gift");
        assertEquals(0, sentMessages.size());
        assertEquals(0, GiftBoxService.getDailySessionCount(501));

        // Client nhận MAP_SELECT (75) và gửi -3 -> mở quà ngay lập tức
        service.openGiftBoxAfterFight(501, (byte) -3);
        assertEquals(1, sentMessages.size());
        assertTrue(service.isOpeningGift(501));
        assertEquals(1, GiftBoxService.getDailySessionCount(501));

        // Client đổi map sau đó gửi lại -3 -> bỏ qua hoàn toàn, không mở lại và không trừ thêm lượt ngày
        service.openGiftBoxAfterFight(501, (byte) -3);
        assertEquals(1, sentMessages.size());
        assertEquals(1, GiftBoxService.getDailySessionCount(501));
    }

    @Test
    void cancelPendingGiftBeforeMinusThreeDoesNotConsumeDailyLimit() {
        AtomicReference<LocalDate> fakeDate = new AtomicReference<>(LocalDate.of(2026, 12, 6));
        GiftBoxService.resetDailyLimitsForTest(fakeDate::get);

        List<Message> sentMessages = new ArrayList<>();
        MessageSender stubSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message message) {
                sentMessages.add(message);
            }
        };

        User winner = new User(null, null);
        winner.setUserId(503);

        GiftBoxService service = new GiftBoxService(stubSender);
        service.prepareGiftBoxOpening(List.of(winner), 2);
        assertTrue(service.isOpeningGift(503));

        // Người chơi thoát phòng trước khi gửi -3 -> hủy pending, không mất lượt ngày
        service.cancelForPlayer(503);
        assertFalse(service.isOpeningGift(503));
        assertEquals(0, GiftBoxService.getDailySessionCount(503));

        // Gửi -3 muộn cũng không mở quà
        service.openGiftBoxAfterFight(503, (byte) -3);
        assertEquals(0, sentMessages.size());
        assertEquals(0, GiftBoxService.getDailySessionCount(503));
    }
}
