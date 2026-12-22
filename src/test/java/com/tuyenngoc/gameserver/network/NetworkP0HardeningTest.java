package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageRouter;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.network.SessionHandler;
import com.tuyenngoc.gameserver.network.codec.MessageDecoder;
import com.tuyenngoc.gameserver.network.codec.MessageEncoder;
import com.tuyenngoc.gameserver.service.ConnectionBlockerService;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.handler.timeout.IdleStateEvent;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class NetworkP0HardeningTest {

    private static ByteBuf encodePlainFrame(byte cmd, byte[] body) {
        ByteBuf buf = Unpooled.buffer(3 + body.length);
        buf.writeByte(cmd);
        buf.writeShort(body.length);
        buf.writeBytes(body);
        return buf;
    }

    private static ByteBuf encodeEncryptedFrame(byte[] key, int[] curW, byte cmd, byte[] body) {
        ByteBuf buf = Unpooled.buffer(3 + body.length);
        buf.writeByte(xorNext(key, curW, cmd));
        buf.writeByte(xorNext(key, curW, (byte) (body.length >> 8)));
        buf.writeByte(xorNext(key, curW, (byte) (body.length & 0xFF)));
        for (byte b : body) {
            buf.writeByte(xorNext(key, curW, b));
        }
        return buf;
    }

    private static byte xorNext(byte[] key, int[] idx, byte b) {
        byte res = (byte) ((key[idx[0]++] & 0xFF) ^ (b & 0xFF));
        if (idx[0] >= key.length) {
            idx[0] = 0;
        }
        return res;
    }

    private static byte[] decodeKeyResponse(ByteBuf response) {
        byte cmd = response.readByte();
        assertEquals(Cmd.GET_KEY, cmd);
        int size = response.readUnsignedShort();
        int keyLen = response.readByte() & 0xFF;
        assertEquals(size - 1, keyLen);
        byte[] key = new byte[keyLen];
        key[0] = response.readByte();
        for (int i = 1; i < keyLen; i++) {
            key[i] = (byte) (response.readByte() ^ key[i - 1]);
        }
        return key;
    }

    @Test
    void keyExchangeSwitchesCodecAtomicallyAndIgnoresDuplicateGetKey() {
        List<Message> received = new CopyOnWriteArrayList<>();
        MessageRouter recordingRouter = new MessageRouter(null, Map.of()) {
            @Override
            public void onMessage(Session session, Message ms) {
                received.add(ms);
            }
        };

        SessionHandler sessionHandler = new SessionHandler(
                null,
                (id, ch) -> new Session(id, ch, recordingRouter, 16),
                60,
                0
        );
        MessageDecoder decoder = new MessageDecoder(sessionHandler);
        MessageEncoder encoder = new MessageEncoder(sessionHandler);
        sessionHandler.setOnKeyExchangeComplete(() -> {
            decoder.setEncrypted(true);
            encoder.setEncrypted(true);
        });

        EmbeddedChannel channel = new EmbeddedChannel(decoder, encoder, sessionHandler);
        try {
            assertFalse(decoder.isEncrypted());
            assertFalse(encoder.isEncrypted());

            // 1. Send GET_KEY in plain
            channel.writeInbound(encodePlainFrame(Cmd.GET_KEY, new byte[0]));
            assertTrue(decoder.isEncrypted(), "Decoder must switch to encrypted immediately after GET_KEY");
            assertTrue(encoder.isEncrypted(), "Encoder must switch to encrypted immediately after GET_KEY");

            ByteBuf keyBuf = channel.readOutbound();
            assertNotNull(keyBuf);
            byte[] key = decodeKeyResponse(keyBuf);
            keyBuf.release();
            assertArrayEquals(sessionHandler.getEncryptionKey(), key);

            // 2. Duplicate GET_KEY (now encrypted) must be ignored without crashing or sending another key
            int[] clientCurW = {0};
            channel.writeInbound(encodeEncryptedFrame(key, clientCurW, Cmd.GET_KEY, new byte[0]));
            assertNull(channel.readOutbound(), "Duplicate GET_KEY must not send a second key response");
            assertTrue(channel.isActive());

            // 3. Subsequent encrypted whitelisted command (SET_PROVIDER) is decoded and enqueued
            channel.writeInbound(encodeEncryptedFrame(key, clientCurW, Cmd.SET_PROVIDER, new byte[]{7}));
            assertTrue(waitUntil(() -> received.size() == 1, 2000));
            assertEquals(Cmd.SET_PROVIDER, received.getFirst().getCommand());
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void unencryptedLoginBeforeGetKeyClosesChannel() {
        MessageRouter noopRouter = new MessageRouter(null, Map.of()) {
            @Override
            public void onMessage(Session session, Message ms) {
                fail("Unencrypted LOGIN must never reach MessageRouter");
            }
        };

        SessionHandler sessionHandler = new SessionHandler(
                null,
                (id, ch) -> new Session(id, ch, noopRouter, 16),
                60,
                0
        );
        MessageDecoder decoder = new MessageDecoder(sessionHandler);
        MessageEncoder encoder = new MessageEncoder(sessionHandler);
        sessionHandler.setOnKeyExchangeComplete(() -> {
            decoder.setEncrypted(true);
            encoder.setEncrypted(true);
        });

        EmbeddedChannel channel = new EmbeddedChannel(decoder, encoder, sessionHandler);
        try {
            channel.writeInbound(encodePlainFrame(Cmd.LOGIN, new byte[]{1, 2, 3}));
            assertFalse(channel.isActive(), "Channel must be closed on unencrypted LOGIN before GET_KEY");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void packetRateLimitClosesFloodingSession() {
        MessageRouter noopRouter = new MessageRouter(null, Map.of()) {
            @Override
            public void onMessage(Session session, Message ms) {
            }
        };

        int limit = 5;
        SessionHandler sessionHandler = new SessionHandler(
                null,
                (id, ch) -> new Session(id, ch, noopRouter, 64),
                limit,
                0
        );
        MessageDecoder decoder = new MessageDecoder(sessionHandler);
        MessageEncoder encoder = new MessageEncoder(sessionHandler);
        sessionHandler.setOnKeyExchangeComplete(() -> {
            decoder.setEncrypted(true);
            encoder.setEncrypted(true);
        });

        EmbeddedChannel channel = new EmbeddedChannel(decoder, encoder, sessionHandler);
        try {
            for (int i = 0; i < limit; i++) {
                channel.writeInbound(encodePlainFrame(Cmd.SET_PROVIDER, new byte[]{1}));
                assertTrue(channel.isActive(), "Should stay active up to limit");
            }
            // Exceeding limit closes the channel
            channel.writeInbound(encodePlainFrame(Cmd.SET_PROVIDER, new byte[]{1}));
            assertFalse(channel.isActive(), "Channel must close when rate limit is exceeded");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void unauthenticatedSessionTimesOutEvenWhenSendingPing() {
        AtomicReference<Session> sessionRef = new AtomicReference<>();
        MessageRouter noopRouter = new MessageRouter(null, Map.of()) {
            @Override
            public void onMessage(Session session, Message ms) {
            }
        };

        SessionHandler sessionHandler = new SessionHandler(
                null,
                (id, ch) -> {
                    Session s = new Session(id, ch, noopRouter, 16);
                    sessionRef.set(s);
                    return s;
                },
                60,
                5
        );
        MessageDecoder decoder = new MessageDecoder(sessionHandler);
        MessageEncoder encoder = new MessageEncoder(sessionHandler);
        sessionHandler.setOnKeyExchangeComplete(() -> {
            decoder.setEncrypted(true);
            encoder.setEncrypted(true);
        });

        EmbeddedChannel channel = new EmbeddedChannel(decoder, encoder, sessionHandler);
        try {
            assertTrue(channel.isActive());
            // Sending PING while not logged in must NOT prevent login timeout
            channel.writeInbound(encodePlainFrame(Cmd.PING, new byte[]{0, 0, 0, 1}));
            assertTrue(channel.isActive());

            channel.advanceTimeBy(6, TimeUnit.SECONDS);
            channel.runScheduledPendingTasks();

            assertFalse(channel.isActive(), "Unauthenticated session must close after login timeout");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void authenticatedSessionDoesNotHitLoginTimeout() {
        AtomicReference<Session> sessionRef = new AtomicReference<>();
        MessageRouter noopRouter = new MessageRouter(null, Map.of()) {
            @Override
            public void onMessage(Session session, Message ms) {
            }
        };

        SessionHandler sessionHandler = new SessionHandler(
                null,
                (id, ch) -> {
                    Session s = new Session(id, ch, noopRouter, 16);
                    sessionRef.set(s);
                    return s;
                },
                60,
                5
        );
        MessageDecoder decoder = new MessageDecoder(sessionHandler);
        MessageEncoder encoder = new MessageEncoder(sessionHandler);

        EmbeddedChannel channel = new EmbeddedChannel(decoder, encoder, sessionHandler);
        try {
            User user = new User(sessionRef.get(), null);
            user.setLogged(true);
            sessionRef.get().setUser(user);

            channel.advanceTimeBy(6, TimeUnit.SECONDS);
            channel.runScheduledPendingTasks();

            assertTrue(channel.isActive(), "Logged-in session must not be closed by login timeout");
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void boundedQueueClosesChannelOnOverflow() {
        EmbeddedChannel channel = new EmbeddedChannel();
        MessageRouter noopRouter = new MessageRouter(null, Map.of()) {
            @Override
            public void onMessage(Session session, Message ms) {
            }
        };
        // Do not start consumer loop so queue fills deterministically
        Session session = new Session(1L, channel, noopRouter, 2);
        try {
            assertTrue(session.enqueueMessage(new Message(Cmd.SET_PROVIDER, new byte[]{1})));
            assertTrue(session.enqueueMessage(new Message(Cmd.SET_PROVIDER, new byte[]{2})));
            assertTrue(channel.isActive());

            assertFalse(session.enqueueMessage(new Message(Cmd.SET_PROVIDER, new byte[]{3})));
            assertFalse(channel.isActive(), "Channel must close when bounded queue overflows");
        } finally {
            session.cleanup();
            channel.finishAndReleaseAll();
        }
    }

    @Test
    void sessionHandlerHandlesExceptionAndIdleWithoutNpeWhenSessionIsNull() {
        SessionHandler handler = new SessionHandler(null, Session::new, 60, 0);
        io.netty.channel.ChannelInboundHandlerAdapter blocker = new io.netty.channel.ChannelInboundHandlerAdapter() {
            @Override
            public void channelActive(io.netty.channel.ChannelHandlerContext ctx) {
                // Intentionally do not propagate channelActive so SessionHandler.session stays null
            }
        };
        EmbeddedChannel channel = new EmbeddedChannel(blocker, handler);
        try {
            assertDoesNotThrow(() -> channel.pipeline().fireUserEventTriggered(IdleStateEvent.READER_IDLE_STATE_EVENT));
            assertFalse(channel.isActive(), "Channel should close on READER_IDLE even when session is null");
        } finally {
            channel.finishAndReleaseAll();
        }

        SessionHandler handler2 = new SessionHandler(null, Session::new, 60, 0);
        io.netty.channel.ChannelInboundHandlerAdapter blocker2 = new io.netty.channel.ChannelInboundHandlerAdapter() {
            @Override
            public void channelActive(io.netty.channel.ChannelHandlerContext ctx) {
                // Intentionally do not propagate channelActive so SessionHandler.session stays null
            }
        };
        EmbeddedChannel channel2 = new EmbeddedChannel(blocker2, handler2);
        try {
            assertDoesNotThrow(() -> channel2.pipeline().fireExceptionCaught(new RuntimeException("early error")));
            assertFalse(channel2.isActive(), "Channel should close on exceptionCaught even when session is null");
        } finally {
            channel2.finishAndReleaseAll();
        }
    }

    @Test
    void connectionBlockerServiceIsAtomicUnderConcurrency() throws InterruptedException {
        int maxPerIp = 8;
        ConnectionBlockerService service = new ConnectionBlockerService(maxPerIp);
        String ip = "192.168.1.10";
        int threads = 16;
        int iterations = 500;

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        AtomicInteger maxObserved = new AtomicInteger(0);
        CountDownLatch done = new CountDownLatch(threads);
        List<Throwable> errors = new CopyOnWriteArrayList<>();

        try {
            for (int t = 0; t < threads; t++) {
                pool.submit(() -> {
                    try {
                        for (int i = 0; i < iterations; i++) {
                            if (service.tryIncrementConnection(ip)) {
                                int current = service.getConnectionCount(ip);
                                maxObserved.accumulateAndGet(current, Math::max);
                                Thread.yield();
                                service.decrementConnection(ip);
                            }
                        }
                    } catch (Throwable ex) {
                        errors.add(ex);
                    } finally {
                        done.countDown();
                    }
                });
            }

            assertTrue(done.await(10, TimeUnit.SECONDS));
            assertTrue(errors.isEmpty(), "No exceptions expected: " + errors);
            assertTrue(maxObserved.get() <= maxPerIp, "Observed count exceeded limit: " + maxObserved.get());
            assertEquals(0, service.getConnectionCount(ip), "All connections must be cleaned up back to 0");
        } finally {
            pool.shutdownNow();
        }
    }

    private static boolean waitUntil(java.util.function.BooleanSupplier condition, long timeoutMs) {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return true;
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return condition.getAsBoolean();
    }
}
