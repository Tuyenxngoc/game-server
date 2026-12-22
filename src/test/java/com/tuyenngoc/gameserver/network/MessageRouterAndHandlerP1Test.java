package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.UserAction;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.entity.FightItem;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageRouter;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.network.codec.MessageEncoder;
import com.tuyenngoc.gameserver.network.handler.*;
import com.tuyenngoc.gameserver.server.FightItemManager;
import io.netty.buffer.ByteBuf;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.codec.EncoderException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.DataOutputStream;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class MessageRouterAndHandlerP1Test {

    @BeforeAll
    static void setupBeans() {
        ApplicationContext.getInstance().registerBean(MessageSender.class, new MessageSender(null));
    }

    private static MessageRouter createFullSingletonRouter() {
        return new MessageRouter(
                new AuthMessageHandler(null, null, null, null, null, null, null, null),
                new ClanMessageHandler(null),
                new FriendMessageHandler(null, null),
                new ShopMessageHandler(null, null, null),
                new ResourceMessageHandler(null),
                new MissionMessageHandler(),
                new FormulaMessageHandler(),
                new RoomMessageHandler(null),
                new FightWaitMessageHandler(null, null),
                new FightManagerMessageHandler(null),
                new InventoryMessageHandler(null, null),
                new LeaderboardMessageHandler(null),
                new SpinMessageHandler(),
                new PaymentMessageHandler(null, null, null, null),
                new CharacterMessageHandler()
        );
    }

    @Test
    void routerEnforcesAllowedUserStatesCentrally() {
        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            MessageRouter router = createFullSingletonRouter();
            Session session = new Session(1L, channel, router, 16);
            User user = new User(session, null);
            user.setUserId(10);
            user.setLogged(true);
            session.setUser(user);

            assertTrue(router.getRegisteredRouteCount() >= 70, "All game commands should be registered in dispatch table");

            // WAITING: lobby/shop/join allowed, combat & room controls rejected
            user.setState(UserState.WAITING);
            assertTrue(router.isStateAllowed(session, Cmd.JOIN_ANY_BOARD));
            assertTrue(router.isStateAllowed(session, Cmd.BUY_EQUIP));
            assertTrue(router.isStateAllowed(session, Cmd.BUY_ITEM));
            assertTrue(router.isStateAllowed(session, Cmd.RULET));
            assertFalse(router.isStateAllowed(session, Cmd.FIRE_ARMY));
            assertFalse(router.isStateAllowed(session, Cmd.READY));
            assertFalse(router.isStateAllowed(session, Cmd.GET_LUCKYGIFT));

            // WAIT_FIGHT: room controls + BUY_ITEM allowed, JOIN_ANY_BOARD & BUY_EQUIP & FIRE_ARMY rejected
            user.setState(UserState.WAIT_FIGHT);
            assertTrue(router.isStateAllowed(session, Cmd.READY));
            assertTrue(router.isStateAllowed(session, Cmd.BUY_ITEM));
            assertTrue(router.isStateAllowed(session, Cmd.CHAT_TO_BOARD));
            assertTrue(router.isStateAllowed(session, Cmd.GET_LUCKYGIFT));
            assertFalse(router.isStateAllowed(session, Cmd.JOIN_ANY_BOARD));
            assertFalse(router.isStateAllowed(session, Cmd.BUY_EQUIP));
            assertFalse(router.isStateAllowed(session, Cmd.FIRE_ARMY));

            // FIGHTING: combat + board chat/leave/gift allowed, shop/spin/room-join rejected
            user.setState(UserState.FIGHTING);
            assertTrue(router.isStateAllowed(session, Cmd.FIRE_ARMY));
            assertTrue(router.isStateAllowed(session, Cmd.MOVE_ARMY));
            assertTrue(router.isStateAllowed(session, Cmd.CHAT_TO_BOARD));
            assertTrue(router.isStateAllowed(session, Cmd.GET_LUCKYGIFT));
            assertFalse(router.isStateAllowed(session, Cmd.BUY_ITEM));
            assertFalse(router.isStateAllowed(session, Cmd.BUY_EQUIP));
            assertFalse(router.isStateAllowed(session, Cmd.RULET));
            assertFalse(router.isStateAllowed(session, Cmd.READY));

            // TRAINING: training shoot allowed, combat & shop rejected
            user.setState(UserState.TRAINING);
            assertTrue(router.isStateAllowed(session, Cmd.TRAININGSHOOT));
            assertTrue(router.isStateAllowed(session, Cmd.TRAINING));
            assertFalse(router.isStateAllowed(session, Cmd.FIRE_ARMY));
            assertFalse(router.isStateAllowed(session, Cmd.GET_LUCKYGIFT));
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void routerClosesSessionAfterMalformedPayloadThresholdAndIsolatesPerSessionCounts() {
        EmbeddedChannel ch1 = new EmbeddedChannel();
        EmbeddedChannel ch2 = new EmbeddedChannel();
        try {
            AtomicInteger calls = new AtomicInteger(0);
            MessageRouter sharedRouter = new MessageRouter(null, Map.of(
                    Cmd.CHECK_CROSS, new MessageRouter.RouteEntry((s, ms) -> {
                        calls.incrementAndGet();
                        ms.reader().readByte(); // Force EOFException on empty payload
                    }, EnumSet.of(UserState.FIGHTING))
            ));

            Session s1 = new Session(2L, ch1, sharedRouter, 16);
            User u1 = new User(s1, null);
            u1.setUserId(20);
            u1.setState(UserState.FIGHTING);
            u1.setLogged(true);
            s1.setUser(u1);

            Session s2 = new Session(3L, ch2, sharedRouter, 16);
            User u2 = new User(s2, null);
            u2.setUserId(21);
            u2.setState(UserState.FIGHTING);
            u2.setLogged(true);
            s2.setUser(u2);

            for (int i = 0; i < MessageRouter.MAX_MALFORMED_PACKETS - 1; i++) {
                sharedRouter.onMessage(s1, new Message(Cmd.CHECK_CROSS, new byte[0]));
                assertTrue(ch1.isActive(), "Channel 1 should remain active before threshold");
            }
            // Session 2's own malformed packet must NOT trip Session 1, and Session 1's 5th must NOT trip Session 2
            sharedRouter.onMessage(s2, new Message(Cmd.CHECK_CROSS, new byte[0]));
            assertTrue(ch1.isActive());
            assertTrue(ch2.isActive());

            sharedRouter.onMessage(s1, new Message(Cmd.CHECK_CROSS, new byte[0]));
            assertEquals(MessageRouter.MAX_MALFORMED_PACKETS + 1, calls.get());
            assertFalse(ch1.isActive(), "Session 1 must close after exceeding malformed packet threshold");
            assertTrue(ch2.isActive(), "Session 2 must remain unaffected by Session 1's malformed count");
        } finally {
            ch1.finishAndReleaseAll();
            ch2.finishAndReleaseAll();
        }
    }

    @Test
    void perSessionTransactionStateIsIsolatedAcrossSessions() {
        Session s1 = new Session(10L, null, null, 16);
        Session s2 = new Session(11L, null, null, 16);

        s1.getInventoryTransactionState().setUserAction(UserAction.SELL_GEM);
        s1.getInventoryTransactionState().setTotalTransactionAmount(9999);
        s1.setLastSpinTime(123456L);
        s1.setTimeSinceLeftRoom(654321L);

        assertNull(s2.getInventoryTransactionState().getUserAction());
        assertEquals(0, s2.getInventoryTransactionState().getTotalTransactionAmount());
        assertEquals(0L, s2.getLastSpinTime());
        assertEquals(0L, s2.getTimeSinceLeftRoom());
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

            FightWaitMessageHandler fwHandler = new FightWaitMessageHandler(null, null);
            assertDoesNotThrow(() -> fwHandler.openLuckyGift(session, new Message(Cmd.GET_LUCKYGIFT, new byte[]{0})));
            assertDoesNotThrow(() -> fwHandler.setReady(session, new Message(Cmd.READY, new byte[]{1})));
            assertDoesNotThrow(() -> fwHandler.handleStartGame(session));
            assertDoesNotThrow(() -> fwHandler.handleChangeTeam(session));

            // Negative size in handleCheckCross must not throw NegativeArraySizeException
            user.setState(UserState.FIGHTING);
            FightManagerMessageHandler fmHandler = new FightManagerMessageHandler(null);
            assertDoesNotThrow(() -> fmHandler.handleCheckCross(session, new Message(Cmd.CHECK_CROSS, new byte[]{-1})));
            assertDoesNotThrow(() -> fmHandler.handleCheckCross(session, new Message(Cmd.CHECK_CROSS, new byte[]{100})));
            assertDoesNotThrow(() -> fmHandler.movePlayer(session, new Message(Cmd.MOVE_ARMY, new byte[]{0, 1, 0, 2})));
            assertDoesNotThrow(() -> fmHandler.skipTurn(session));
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

            ShopMessageHandler shopHandler = new ShopMessageHandler(null, null, null);

            // quantity = -1 with buyXu = -1 used to yield total = +1 and pass!
            shopHandler.handlePurchaseItem(session, new Message(Cmd.BUY_ITEM, new byte[]{0, 0, -1}));
            assertEquals(5000, user.getXu(), "Xu must not change on negative quantity");
            assertEquals(5, user.getFightItems()[0], "Item quantity must not change on negative quantity");

            // quantity = 0 must also be rejected
            shopHandler.handlePurchaseItem(session, new Message(Cmd.BUY_ITEM, new byte[]{0, 0, 0}));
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
