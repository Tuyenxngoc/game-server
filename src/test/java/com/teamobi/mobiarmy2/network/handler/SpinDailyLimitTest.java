package com.teamobi.mobiarmy2.network.handler;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.GameString;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.network.Session;
import com.teamobi.mobiarmy2.server.FightItemManager;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpinDailyLimitTest {

    private final List<String> serverMessages = new ArrayList<>();

    @Test
    void refusesSpinPastDailyLimitWithoutChargingXu() throws Exception {
        SpinMessageHandler handler = newHandler();
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            Session session = new Session(1L, channel, null, 16);
            // userId riêng để không đụng bộ đếm static của các test khác
            User user = newUser(session, 900_001, 1_000_000);
            session.setUser(user);

            for (int i = 0; i < SpinMessageHandler.MAX_DAILY_SPINS; i++) {
                spin(handler, session);
            }
            assertTrue(serverMessages.isEmpty(), "Spins within the limit should succeed: " + serverMessages);
            int xuAfterLimit = user.getXu();

            spin(handler, session);

            assertEquals(List.of(GameString.createSpinDailyLimitMessage(SpinMessageHandler.MAX_DAILY_SPINS)),
                    serverMessages);
            assertEquals(xuAfterLimit, user.getXu(), "Refused spin must not charge xu");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void insufficientFundsDoesNotUseADailySpin() throws Exception {
        SpinMessageHandler handler = newHandler();
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            Session session = new Session(2L, channel, null, 16);
            int userId = 900_002;
            User user = newUser(session, userId, 0);
            session.setUser(user);

            spin(handler, session);

            assertEquals(List.of(GameString.INSUFFICIENT_FUNDS), serverMessages);
            assertEquals(0, SpinMessageHandler.DAILY_SPIN_LIMITER.getUsedToday(userId));
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private SpinMessageHandler newHandler() {
        MessageSender capturing = new MessageSender(null) {
            @Override
            public void sendTo(Session session, Message message) {
                // bỏ qua gói RULET trong test
            }

            @Override
            public void sendServerMessage(User user, String message) {
                serverMessages.add(message);
            }
        };
        ApplicationContext.getInstance().registerBean(MessageSender.class, capturing);
        return new SpinMessageHandler();
    }

    private static User newUser(Session session, int userId, int xu) {
        User user = new User(session, null);
        user.setUserId(userId);
        user.setXu(xu);
        user.setActiveCharacterId((byte) 0);
        user.setLevels(new int[]{1});
        user.setXps(new int[]{0});
        user.setPoints(new int[]{0});
        user.setFightItems(new byte[FightItemManager.FIGHT_ITEMS.size()]);
        return user;
    }

    private static void spin(SpinMessageHandler handler, Session session) throws Exception {
        // Bỏ qua thời gian chờ 5 giây giữa 2 lượt quay
        session.setLastSpinTime(0);
        handler.handleSpinWheel(session, new Message(Cmd.RULET, new byte[]{0}));
    }
}
