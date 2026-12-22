package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.User;
import io.netty.channel.Channel;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
public class Session {
    public static final int DEFAULT_QUEUE_CAPACITY = 256;
    private static final ExecutorService VIRTUAL_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
    private static final Message POISON_PILL = new PoisonMessage();
    private static final Set<Byte> WHITE_LIST_CMDS = Set.of(
            Cmd.LOGIN,
            Cmd.REGISTER_2,
            Cmd.SET_PROVIDER,
            Cmd.VERSION_CODE,
            Cmd.GET_STRING);

    @Getter
    private final long sessionId;
    private final Channel channel;

    @Getter
    private final String ipAddress;

    @Setter
    @Getter
    private String platform;

    @Setter
    @Getter
    private String version;

    @Setter
    @Getter
    private byte provider = -1;

    @Setter
    @Getter
    private String agent;

    @Getter
    @Setter
    private volatile User user;

    @Getter
    @Setter
    private long timeSinceLeftRoom;

    @Getter
    @Setter
    private long lastSpinTime;

    private InventoryTransactionState inventoryTransactionState;
    private int malformedPacketCount;

    private final MessageRouter messageRouter;
    private final BlockingQueue<Message> messageQueue;
    private final AtomicBoolean started = new AtomicBoolean(false);
    private volatile boolean running = true;

    public Session(long sessionId, Channel channel) {
        this(sessionId, channel, ApplicationContext.getInstance().getBean(MessageRouter.class), DEFAULT_QUEUE_CAPACITY);
    }

    public Session(long sessionId, Channel channel, MessageRouter messageRouter, int queueCapacity) {
        this.sessionId = sessionId;
        this.channel = channel;
        this.ipAddress = extractIpAddress(channel);
        this.messageRouter = messageRouter;
        this.messageQueue = new ArrayBlockingQueue<>(queueCapacity);
    }

    private static String extractIpAddress(Channel channel) {
        if (channel == null) {
            return "unknown";
        }
        SocketAddress remoteAddress = channel.remoteAddress();
        if (remoteAddress instanceof InetSocketAddress inet) {
            return inet.getAddress().getHostAddress();
        }
        return remoteAddress != null ? remoteAddress.toString() : "unknown";
    }

    public InventoryTransactionState getInventoryTransactionState() {
        if (inventoryTransactionState == null) {
            inventoryTransactionState = new InventoryTransactionState();
        }
        return inventoryTransactionState;
    }

    public int incrementMalformedPacketCount() {
        return ++malformedPacketCount;
    }

    public void start() {
        if (running && started.compareAndSet(false, true)) {
            VIRTUAL_EXECUTOR.submit(this::processLoop);
        }
    }

    void sendMessage(Message msg) {
        if (msg == null || channel == null || !channel.isActive()) {
            return;
        }

        if (log.isDebugEnabled()) {
            log.debug("Server sends ms {} to client {}", Cmd.getCmdNameByValue(msg.getCommand()), sessionId);
        }

        channel.writeAndFlush(msg);
    }

    private void processLoop() {
        try {
            while (running) {
                Message msg = messageQueue.take();

                // Check for poison pill
                if (msg instanceof PoisonMessage) {
                    break;
                }

                messageRouter.onMessage(this, msg);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            // Cleanup on exit
            if (isUserLoggedIn() && messageRouter != null && messageRouter.getAuthMessageHandler() != null) {
                messageRouter.getAuthMessageHandler().handleUserLogoutCleanup(this);
            }
        }
    }

    public boolean enqueueMessage(Message msg) {
        if (!running || !isActive() || !isAuthorized(msg)) {
            return false;
        }

        if (!messageQueue.offer(msg)) {
            log.warn("Message queue full for session {}, closing connection", sessionId);
            closeChannel();
            return false;
        }
        return true;
    }

    public boolean isActive() {
        return channel != null && channel.isActive();
    }

    private boolean isAuthorized(Message msg) {
        if (WHITE_LIST_CMDS.contains(msg.getCommand())) {
            return true;
        }
        return isUserLoggedIn();
    }

    public boolean isUserLoggedIn() {
        User currentUser = this.user;
        return currentUser != null && currentUser.isLogged();
    }

    public void closeChannel() {
        if (isActive()) {
            channel.close();
        }
    }

    public void cleanup() {
        if (!running) {
            return;
        }
        running = false;

        if (!started.get()) {
            messageQueue.clear();
            return;
        }

        messageQueue.clear();
        while (!messageQueue.offer(POISON_PILL)) {
            messageQueue.poll();
        }
    }

    public static void shutdownExecutor() {
        VIRTUAL_EXECUTOR.shutdown();
        try {
            if (!VIRTUAL_EXECUTOR.awaitTermination(10, TimeUnit.SECONDS)) {
                log.warn("Executor did not terminate in time, forcing shutdown...");
                VIRTUAL_EXECUTOR.shutdownNow();
            }
        } catch (InterruptedException e) {
            log.error("Interrupted while waiting for executor shutdown", e);
            VIRTUAL_EXECUTOR.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
