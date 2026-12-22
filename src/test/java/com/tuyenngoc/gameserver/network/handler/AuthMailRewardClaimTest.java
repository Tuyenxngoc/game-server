package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.dao.UserMailDAO;
import com.tuyenngoc.gameserver.dto.UserMailDTO;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.MessageSender;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.tuyenngoc.gameserver.network.handler.AuthMessageHandler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AuthMailRewardClaimTest {

    private static final class RecordingMessageSender extends MessageSender {
        final List<String> adminMessages = new ArrayList<>();

        RecordingMessageSender() {
            super(null);
        }

        @Override
        public void sendAdminMessage(User user, String message) {
            adminMessages.add(message);
        }
    }

    private static final class FakeUserMailDAO extends UserMailDAO {
        private final List<UserMailDTO> unclaimed;
        private final Set<Long> claimedIds = new HashSet<>();

        FakeUserMailDAO(List<UserMailDTO> unclaimed) {
            super(null);
            this.unclaimed = unclaimed;
        }

        @Override
        public List<UserMailDTO> findUnclaimedByUserId(int userId) {
            return unclaimed;
        }

        @Override
        public boolean markClaimed(long userMailId) {
            return claimedIds.add(userMailId);
        }
    }

    @Test
    void claimPendingRewardsAppliesXuLuongAndLegacyWithoutDuplication() {
        RecordingMessageSender sender = new RecordingMessageSender();
        ApplicationContext.getInstance().registerBean(MessageSender.class, sender);

        UserMailDTO mail1 = new UserMailDTO(1L, 42, "Top 1", "Thưởng top 1", "XU", "{\"amount\":30000}", "TOP_CUP", 20261213L);
        UserMailDTO mail2 = new UserMailDTO(2L, 42, "Quà lượng", "Thưởng lượng", "LUONG", "{\"amount\":25}", "EVENT", 1L);
        UserMailDTO mail3 = new UserMailDTO(3L, 42, "Quà XP", "Thưởng XP", "XP", "{\"amount\":500}", "ADMIN", 2L);
        // Simulate a duplicate entry with same mailId to verify idempotency via markClaimed
        UserMailDTO mail1Dup = new UserMailDTO(1L, 42, "Top 1", "Thưởng top 1", "XU", "{\"amount\":30000}", "TOP_CUP", 20261213L);

        FakeUserMailDAO mailDAO = new FakeUserMailDAO(List.of(mail1, mail2, mail3, mail1Dup));
        AuthMessageHandler handler = new AuthMessageHandler(
                null, null, null, null, mailDAO, null, null, null, null
        );

        User user = new User(null, null);
        user.setUserId(42);
        user.setXu(5000);
        user.setLuong(10);
        user.setActiveCharacterId((byte) 0);
        user.setLevels(new int[]{1});
        user.setXps(new int[]{100});
        user.setPoints(new int[]{0});

        handler.claimPendingRewards(user);

        assertEquals(5000 + 30000, user.getXu());
        assertEquals(10 + 25, user.getLuong());
        assertEquals(100 + 500, user.getCurrentXp());
        assertEquals(3, sender.adminMessages.size());
        assertTrue(sender.adminMessages.contains("Thưởng top 1"));
        assertTrue(sender.adminMessages.contains("Thưởng lượng"));
        assertTrue(sender.adminMessages.contains("Thưởng XP"));

        // Calling a second time must not grant anything again
        handler.claimPendingRewards(user);
        assertEquals(35000, user.getXu());
        assertEquals(35, user.getLuong());
        assertEquals(600, user.getCurrentXp());
        assertEquals(3, sender.adminMessages.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "5000000000", "{\"amount\":5000000000}", "{\"amount\":-5000000000}",
            "1.5", "{\"amount\":1.5}", "{\"amount\":", "{\"amount\":\"abc\"}"
    })
    void parseRewardAmountRejectsValuesThatAreNotExactInts(String rewardValue) {
        assertEquals(0, UserMailDAO.parseRewardAmount(rewardValue));
    }

    @ParameterizedTest
    @ValueSource(strings = {"30000", "{\"amount\":30000}", "{\"xu\":30000}", "{\"value\":30000}"})
    void parseRewardAmountAcceptsSupportedFormats(String rewardValue) {
        assertEquals(30_000, UserMailDAO.parseRewardAmount(rewardValue));
    }

    @Test
    void invalidMailsAreLoggedAndStayUnclaimedWithoutBlockingValidOnes() {
        RecordingMessageSender sender = new RecordingMessageSender();
        ApplicationContext.getInstance().registerBean(MessageSender.class, sender);
        FakeUserMailDAO mailDAO = new FakeUserMailDAO(List.of(
                new UserMailDTO(11L, 42, "Quá lớn", "a", "XU", "{\"amount\":5000000000}", "ADMIN", 1L),
                new UserMailDTO(12L, 42, "Sai loại", "b", "ITEM", "{\"amount\":5}", "ADMIN", 2L),
                new UserMailDTO(13L, 42, "Thiếu nhân vật", "c", "XP", "{\"amount\":5}", "ADMIN", 3L),
                new UserMailDTO(14L, 42, "Hợp lệ", "d", "XU", "{\"amount\":100}", "ADMIN", 4L)
        ));
        AuthMessageHandler handler = new AuthMessageHandler(
                null, null, null, null, mailDAO, null, null, null, null
        );
        User user = new User(null, null);
        user.setUserId(42);
        user.setXu(5000);

        Logger logger = (Logger) LoggerFactory.getLogger(AuthMessageHandler.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            handler.claimPendingRewards(user);
        } finally {
            logger.detachAppender(appender);
        }

        assertEquals(5100, user.getXu());
        assertEquals(Set.of(14L), mailDAO.claimedIds);
        List<String> warnings = appender.list.stream()
                .filter(event -> event.getLevel() == Level.WARN)
                .map(ILoggingEvent::getFormattedMessage)
                .toList();
        assertEquals(3, warnings.size());
        assertTrue(warnings.get(0).contains("mail 11 "));
        assertTrue(warnings.get(1).contains("mail 12 "));
        assertTrue(warnings.get(2).contains("mail 13 "));
    }
}
