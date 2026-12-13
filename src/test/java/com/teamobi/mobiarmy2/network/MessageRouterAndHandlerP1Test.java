package com.teamobi.mobiarmy2.network;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.UserState;
import com.teamobi.mobiarmy2.entity.FightItem;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.network.codec.MessageEncoder;
import com.teamobi.mobiarmy2.network.handler.FightManagerMessageHandler;
import com.teamobi.mobiarmy2.network.handler.FightWaitMessageHandler;
import com.teamobi.mobiarmy2.network.handler.ShopMessageHandler;
import com.teamobi.mobiarmy2.server.FightItemManager;
import io.netty.buffer.ByteBuf;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.EncoderException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.DataOutputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MessageRouterAndHandlerP1Test {

    @BeforeAll
    static void setupBeans() {
        ApplicationContext.getInstance().registerBean(MessageSender.class, new MessageSender(null));
    }

    @Test
    void routerEnforcesAllowedUserStatesCentrally() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            Session session = new Session(1L, channel, null, 16);
            User user = new User(session, null);
            user.setUserId(10);
            user.setLogged(true);
            session.setUser(user);

            MessageRouter router = new MessageRouter(session, null);

            // WAITING: lobby/shop/join allowed, combat & room controls rejected
            user.setState(UserState.WAITING);
            assertTrue(router.isStateAllowed(Cmd.JOIN_ANY_BOARD));
            assertTrue(router.isStateAllowed(Cmd.BUY_EQUIP));
            assertTrue(router.isStateAllowed(Cmd.BUY_ITEM));
            assertTrue(router.isStateAllowed(Cmd.RULET));
            assertFalse(router.isStateAllowed(Cmd.FIRE_ARMY));
            assertFalse(router.isStateAllowed(Cmd.READY));
            assertFalse(router.isStateAllowed(Cmd.GET_LUCKYGIFT));

            // WAIT_FIGHT: room controls + BUY_ITEM allowed, JOIN_ANY_BOARD & BUY_EQUIP & FIRE_ARMY rejected
            user.setState(UserState.WAIT_FIGHT);
            assertTrue(router.isStateAllowed(Cmd.READY));
            assertTrue(router.isStateAllowed(Cmd.BUY_ITEM));
            assertTrue(router.isStateAllowed(Cmd.CHAT_TO_BOARD));
            assertTrue(router.isStateAllowed(Cmd.GET_LUCKYGIFT));
            assertFalse(router.isStateAllowed(Cmd.JOIN_ANY_BOARD));
            assertFalse(router.isStateAllowed(Cmd.BUY_EQUIP));
            assertFalse(router.isStateAllowed(Cmd.FIRE_ARMY));

            // FIGHTING: combat + board chat/leave/gift allowed, shop/spin/room-join rejected
            user.setState(UserState.FIGHTING);
            assertTrue(router.isStateAllowed(Cmd.FIRE_ARMY));
            assertTrue(router.isStateAllowed(Cmd.MOVE_ARMY));
            assertTrue(router.isStateAllowed(Cmd.CHAT_TO_BOARD));
            assertTrue(router.isStateAllowed(Cmd.GET_LUCKYGIFT));
            assertFalse(router.isStateAllowed(Cmd.BUY_ITEM));
            assertFalse(router.isStateAllowed(Cmd.BUY_EQUIP));
            assertFalse(router.isStateAllowed(Cmd.RULET));
            assertFalse(router.isStateAllowed(Cmd.READY));

            // TRAINING: training shoot allowed, combat & shop rejected
            user.setState(UserState.TRAINING);
            assertTrue(router.isStateAllowed(Cmd.TRAININGSHOOT));
            assertTrue(router.isStateAllowed(Cmd.TRAINING));
            assertFalse(router.isStateAllowed(Cmd.FIRE_ARMY));
            assertFalse(router.isStateAllowed(Cmd.GET_LUCKYGIFT));
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void routerClosesSessionAfterMalformedPayloadThreshold() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            Session session = new Session(2L, channel, null, 16);
            User user = new User(session, null);
            user.setUserId(20);
            user.setState(UserState.FIGHTING);
            user.setLogged(true);
            session.setUser(user);

            MessageRouter router = new MessageRouter(session, null);
            AtomicInteger calls = new AtomicInteger(0);
            router.setFightManagerMessageHandler(new FightManagerMessageHandler(session, null) {
                @Override
                public void handleCheckCross(Message ms) throws java.io.IOException {
                    calls.incrementAndGet();
                    // Force EOFException on empty payload
                    ms.reader().readByte();
                }
            });

            for (int i = 0; i < MessageRouter.MAX_MALFORMED_PACKETS - 1; i++) {
                router.onMessage(new Message(Cmd.CHECK_CROSS, new byte[0]));
                assertTrue(channel.isActive(), "Channel should remain active before threshold");
            }
            // 5th malformed packet closes channel
            router.onMessage(new Message(Cmd.CHECK_CROSS, new byte[0]));
            assertEquals(MessageRouter.MAX_MALFORMED_PACKETS, calls.get());
            assertFalse(channel.isActive(), "Channel must close after exceeding malformed packet threshold");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void fightHandlersSafelyIgnoreNullFightWaitOrFightManagerAndNegativeCrossSize() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            Session session = new Session(3L, channel, null, 16);
            User user = new User(session, null);
            user.setUserId(30);
            user.setState(UserState.TRAINING);
            user.setFightWait(null);
            session.setUser(user);

            MessageSender noopSender = new MessageSender(null);
            FightWaitMessageHandler fwHandler = new FightWaitMessageHandler(session, null, null);
            assertDoesNotThrow(() -> fwHandler.openLuckyGift(new Message(Cmd.GET_LUCKYGIFT, new byte[]{0})));
            assertDoesNotThrow(() -> fwHandler.setReady(new Message(Cmd.READY, new byte[]{1})));
            assertDoesNotThrow(() -> fwHandler.handleStartGame());
            assertDoesNotThrow(() -> fwHandler.handleChangeTeam());

            // Negative size in handleCheckCross must not throw NegativeArraySizeException
            user.setState(UserState.FIGHTING);
            FightManagerMessageHandler fmHandler = new FightManagerMessageHandler(session, null);
            assertDoesNotThrow(() -> fmHandler.handleCheckCross(new Message(Cmd.CHECK_CROSS, new byte[]{-1})));
            assertDoesNotThrow(() -> fmHandler.handleCheckCross(new Message(Cmd.CHECK_CROSS, new byte[]{100})));
            assertDoesNotThrow(() -> fmHandler.movePlayer(new Message(Cmd.MOVE_ARMY, new byte[]{0, 1, 0, 2})));
            assertDoesNotThrow(() -> fmHandler.skipTurn());
            assertNotNull(noopSender);
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void shopPurchaseItemRejectsNonPositiveQuantityAndNegativePrice() throws Exception {
        List<FightItem> snapshot = List.copyOf(FightItemManager.FIGHT_ITEMS);
        FightItem notForSaleInXu = new FightItem();
        notForSaleInXu.setBuyXu((short) -1);
        notForSaleInXu.setBuyLuong((short) 10);
        FightItemManager.FIGHT_ITEMS.clear();
        FightItemManager.FIGHT_ITEMS.add(notForSaleInXu);

        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            Session session = new Session(4L, channel, null, 16);
            User user = new User(session, null);
            user.setUserId(40);
            user.setXu(5000);
            user.setLuong(100);
            user.setFightItems(new byte[]{5});
            session.setUser(user);

            ShopMessageHandler shopHandler = new ShopMessageHandler(session, null, null, null);

            // quantity = -1 with buyXu = -1 used to yield total = +1 and pass!
            shopHandler.handlePurchaseItem(new Message(Cmd.BUY_ITEM, new byte[]{0, 0, -1}));
            assertEquals(5000, user.getXu(), "Xu must not change on negative quantity");
            assertEquals(5, user.getFightItems()[0], "Item quantity must not change on negative quantity");

            // quantity = 0 must also be rejected
            shopHandler.handlePurchaseItem(new Message(Cmd.BUY_ITEM, new byte[]{0, 0, 0}));
            assertEquals(5000, user.getXu());
            assertEquals(5, user.getFightItems()[0]);
        } finally {
            FightItemManager.FIGHT_ITEMS.clear();
            FightItemManager.FIGHT_ITEMS.addAll(snapshot);
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void messageEncoderRejectsOversizedNonRawPayloadAndAllowsOversizedRawCmd() throws Exception {
        byte[] key = new byte[16];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i + 1);
        }
        MessageEncoder encoder = new MessageEncoder(key);
        encoder.setEncrypted(true);

        EmbeddedChannel channel = new EmbeddedChannel(encoder);
        try {
            // Non-raw command > 65535 bytes must throw EncoderException (wrapping IllegalArgumentException)
            Message oversizedNormal = new Message(Cmd.SERVER_MESSAGE);
            DataOutputStream dos1 = oversizedNormal.writer();
            dos1.write(new byte[70_000]);
            dos1.flush();
            assertThrows(EncoderException.class, () -> channel.writeOutbound(oversizedNormal));

            // Raw command (GET_FILEPACK) > 65535 bytes must succeed with 4-byte int length
            Message oversizedRaw = new Message(Cmd.GET_FILEPACK);
            DataOutputStream dos2 = oversizedRaw.writer();
            dos2.write(new byte[70_000]);
            dos2.flush();
            assertTrue(channel.writeOutbound(oversizedRaw));
            ByteBuf out = channel.readOutbound();
            assertNotNull(out);
            assertEquals(1 + 4 + 70_000, out.readableBytes());
            out.release();
        } finally {
            channel.finishAndReleaseAll();
        }
    }
}
