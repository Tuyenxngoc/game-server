package com.teamobi.mobiarmy2.network.handler;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.dao.UserMailDAO;
import com.teamobi.mobiarmy2.dto.UserMailDTO;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.network.MessageSender;
import org.junit.jupiter.api.Test;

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
}
