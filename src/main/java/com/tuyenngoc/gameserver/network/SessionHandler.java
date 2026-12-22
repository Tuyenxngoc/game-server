package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.server.ServerManager;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.timeout.IdleState;
import io.netty.handler.timeout.IdleStateEvent;
import io.netty.util.concurrent.ScheduledFuture;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.io.DataOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;

@Slf4j
public class SessionHandler extends SimpleChannelInboundHandler<Message> {
    static final int DEFAULT_MAX_PACKETS_PER_SECOND = 60;
    static final long DEFAULT_LOGIN_TIMEOUT_SECONDS = 30L;
    private static final Set<Byte> PRE_KEY_METADATA_CMDS = Set.of(
            Cmd.SET_PROVIDER,
            Cmd.VERSION_CODE,
            Cmd.GET_STRING
    );
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final AtomicLong SESSION_ID_GENERATOR = new AtomicLong(1);

    @Getter
    private final byte[] encryptionKey;
    private boolean keySent = false;

    @Setter
    private Runnable onKeyExchangeComplete;

    private Session session;
    private final ServerManager serverManager;
    private final BiFunction<Long, Channel, Session> sessionFactory;
    private final int maxPacketsPerSecond;
    private final long loginTimeoutSeconds;

    private ScheduledFuture<?> loginTimeoutFuture;
    private long rateWindowStartNanos = System.nanoTime();
    private int packetsInCurrentWindow = 0;

    public SessionHandler(ServerManager serverManager) {
        this(serverManager, Session::new, DEFAULT_MAX_PACKETS_PER_SECOND, DEFAULT_LOGIN_TIMEOUT_SECONDS);
    }

    SessionHandler(ServerManager serverManager,
                   BiFunction<Long, Channel, Session> sessionFactory,
                   int maxPacketsPerSecond,
                   long loginTimeoutSeconds) {
        this.serverManager = serverManager;
        this.sessionFactory = sessionFactory;
        this.maxPacketsPerSecond = maxPacketsPerSecond;
        this.loginTimeoutSeconds = loginTimeoutSeconds;
        this.encryptionKey = generateSessionKey();
    }

    private byte[] generateSessionKey() {
        byte[] key = new byte[16];
        RANDOM.nextBytes(key);
        return key;
    }

    private void triggerKeyExchangeComplete() {
        if (onKeyExchangeComplete != null) {
            onKeyExchangeComplete.run();
        }
    }

    private boolean isRateLimited() {
        long now = System.nanoTime();
        if (now - rateWindowStartNanos >= 1_000_000_000L) {
            rateWindowStartNanos = now;
            packetsInCurrentWindow = 1;
            return false;
        }
        return ++packetsInCurrentWindow > maxPacketsPerSecond;
    }

    private void cancelLoginTimeout() {
        if (loginTimeoutFuture != null) {
            loginTimeoutFuture.cancel(false);
            loginTimeoutFuture = null;
        }
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        if (serverManager != null && !serverManager.canAcceptMoreClients()) {
            log.warn("Max clients reached. Rejecting incoming connection from {}", ctx.channel().remoteAddress());
            ctx.close();
            return;
        }

        long sessionId = SESSION_ID_GENERATOR.getAndIncrement();
        Session createdSession = sessionFactory.apply(sessionId, ctx.channel());
        if (serverManager != null && !serverManager.addSession(createdSession)) {
            return;
        }

        this.session = createdSession;
        this.session.start();

        if (loginTimeoutSeconds > 0) {
            loginTimeoutFuture = ctx.executor().schedule(() -> {
                if (session != null && !session.isUserLoggedIn() && ctx.channel().isActive()) {
                    log.warn("Session {} timed out waiting for login after {}s", session.getSessionId(), loginTimeoutSeconds);
                    ctx.close();
                }
            }, loginTimeoutSeconds, TimeUnit.SECONDS);
        }

        log.debug("New client connected: {}", sessionId);
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Message msg) {
        if (session == null) {
            return;
        }

        if (isRateLimited()) {
            log.warn("Session {} exceeded packet rate limit ({}/s), closing connection",
                    session.getSessionId(), maxPacketsPerSecond);
            ctx.close();
            return;
        }

        byte cmd = msg.getCommand();

        if (log.isDebugEnabled()) {
            log.debug("Client {} sends ms {}", session.getSessionId(), Cmd.getCmdNameByValue(cmd));
        }

        if (cmd == Cmd.GET_KEY) {
            if (!keySent) {
                handleGetKey(ctx);
            } else {
                log.warn("Session {} sent duplicate GET_KEY, ignoring", session.getSessionId());
            }
            return;
        }

        if (!keySent) {
            if (cmd == Cmd.LOGIN || cmd == Cmd.REGISTER_2) {
                log.warn("Session {} attempted unencrypted auth command {}, closing connection",
                        session.getSessionId(), cmd);
                ctx.close();
                return;
            }
            if (!PRE_KEY_METADATA_CMDS.contains(cmd)) {
                log.debug("Session {} sent command {} before key exchange, dropping", session.getSessionId(), cmd);
                return;
            }
        }

        if (loginTimeoutFuture != null && session.isUserLoggedIn()) {
            cancelLoginTimeout();
        }

        session.enqueueMessage(msg);
    }

    private void handleGetKey(ChannelHandlerContext ctx) {
        keySent = true;
        try {
            Message ms = new Message(Cmd.GET_KEY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(encryptionKey.length);
            ds.writeByte(encryptionKey[0]);
            for (int i = 1; i < encryptionKey.length; i++) {
                ds.writeByte(encryptionKey[i] ^ encryptionKey[i - 1]);
            }
            ds.flush();

            // Encoder chạy đồng bộ trên EventLoop trong writeAndFlush (với encrypted = false),
            // sau đó bật encrypted = true ngay lập tức cho các gói tiếp theo.
            ChannelFuture future = ctx.writeAndFlush(ms);
            triggerKeyExchangeComplete();
            future.addListener(f -> {
                if (!f.isSuccess()) {
                    ctx.close();
                }
            });
        } catch (IOException e) {
            ctx.close();
        }
    }

    @Override
    public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
        if (evt instanceof IdleStateEvent idleEvent) {
            if (idleEvent.state() == IdleState.READER_IDLE) {
                long sessionId = session != null ? session.getSessionId() : -1;
                log.debug("Session {} timed out due to inactivity", sessionId);
                ctx.close();
            }
        } else {
            super.userEventTriggered(ctx, evt);
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        long sessionId = session != null ? session.getSessionId() : -1;
        if (isExpectedDisconnect(cause)) {
            log.debug("Session {} disconnected abruptly: {}", sessionId, cause.getMessage());
        } else {
            log.error("Session {} error: {}", sessionId, cause.getMessage(), cause);
        }
        ctx.close();
    }

    static boolean isExpectedDisconnect(Throwable cause) {
        if (!(cause instanceof IOException)) {
            return false;
        }
        String msg = cause.getMessage();
        if (msg == null) {
            return false;
        }
        String lower = msg.toLowerCase();
        return lower.contains("connection reset")
                || lower.contains("broken pipe")
                || lower.contains("forcibly closed")
                || lower.contains("connection was aborted")
                || lower.contains("connection aborted");
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        cancelLoginTimeout();
        if (session == null) {
            return;
        }
        log.debug("Client {} disconnected", session.getSessionId());

        session.cleanup();
        if (serverManager != null) {
            serverManager.removeSession(session.getSessionId());
        }
    }
}
