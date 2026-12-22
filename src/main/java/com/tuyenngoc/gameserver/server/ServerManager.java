package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.config.ServerConfig;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.CountdownTimer;
import com.tuyenngoc.gameserver.fight.FightLoopExecutor;
import com.tuyenngoc.gameserver.network.NettyServerInitializer;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.service.GameDataService;
import com.tuyenngoc.gameserver.service.GiftBoxService;
import com.tuyenngoc.gameserver.service.LeaderboardService;
import com.tuyenngoc.gameserver.service.UserAutoSaveService;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
public class ServerManager {
    private final ConcurrentHashMap<Long, Session> sessions = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, Long> userToSession = new ConcurrentHashMap<>();
    @Setter
    @Getter
    private volatile boolean isMaintenanceMode = false;
    private volatile boolean isRunning = false;

    private Channel serverChannel;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;

    private final GameDataService gameDataService;
    private final LeaderboardService leaderboardService;
    private final RoomManager roomManager;
    private final ExchangeLimitManager exchangeLimitManager;
    private final ServerConfig serverConfig;
    private final HikariCPManager hikariCPManager;
    @Setter
    private UserAutoSaveService userAutoSaveService;

    public ServerManager(ServerConfig serverConfig,
                         GameDataService gameDataService,
                         LeaderboardService leaderboardService,
                         RoomManager roomManager,
                         ExchangeLimitManager exchangeLimitManager) {
        this(serverConfig, gameDataService, leaderboardService, roomManager, exchangeLimitManager, null);
    }

    public ServerManager(ServerConfig serverConfig,
                         GameDataService gameDataService,
                         LeaderboardService leaderboardService,
                         RoomManager roomManager,
                         ExchangeLimitManager exchangeLimitManager,
                         HikariCPManager hikariCPManager) {
        this.serverConfig = serverConfig;
        this.gameDataService = gameDataService;
        this.leaderboardService = leaderboardService;
        this.roomManager = roomManager;
        this.exchangeLimitManager = exchangeLimitManager;
        this.hikariCPManager = hikariCPManager;
    }

    public void init() {
        gameDataService.loadServerData();
        gameDataService.setCache();
        leaderboardService.init();

        roomManager.init();

        if (serverConfig.isTet()) {
            exchangeLimitManager.init();
        }
        if (userAutoSaveService != null) {
            userAutoSaveService.start(serverConfig.getAutoSaveIntervalSeconds());
        }
    }

    public void start() {
        if (isRunning) {
            log.warn("Server is already running.");
            return;
        }
        isRunning = true;

        log.info("Starting server...");
        bossGroup = new NioEventLoopGroup(1); // nhận kết nối
        workerGroup = new NioEventLoopGroup(); // xử lý IO

        try {
            ServerBootstrap bootstrap = new ServerBootstrap();
            bootstrap.group(bossGroup, workerGroup)
                    .channel(NioServerSocketChannel.class)
                    .childHandler(new NettyServerInitializer())
                    .option(ChannelOption.SO_BACKLOG, 1024)
                    .childOption(ChannelOption.TCP_NODELAY, true)
                    .childOption(ChannelOption.SO_KEEPALIVE, true);

            int port = serverConfig.getPort();
            serverChannel = bootstrap.bind(port).sync().channel();
            log.info("Netty Server started on port {}", port);

            serverChannel.closeFuture().sync();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Server thread interrupted", e);
        }
    }

    public synchronized void stop() {
        if (!isRunning) {
            log.warn("Server is not running.");
            return;
        }
        isRunning = false;
        isMaintenanceMode = true;

        log.info("Stopping server...");

        // 1. Ngừng nhận kết nối TCP mới ngay lập tức
        if (serverChannel != null && serverChannel.isOpen()) {
            serverChannel.close().syncUninterruptibly();
        }

        // 2. Dừng các scheduler nền không tham gia vào luồng logout
        CountdownTimer.shutdownScheduler();
        GiftBoxService.shutdownScheduler();
        if (userAutoSaveService != null) {
            userAutoSaveService.shutdown();
        }
        if (exchangeLimitManager != null) {
            exchangeLimitManager.shutdown();
        }
        if (leaderboardService != null) {
            leaderboardService.shutdown();
        }

        // 3. Kích hoạt cleanup (đẩy POISON_PILL để lưu DB) trước khi đóng channel
        List<Session> activeSessions = new ArrayList<>(sessions.values());
        for (Session session : activeSessions) {
            session.cleanup();
            session.closeChannel();
        }

        // 4. Đợi toàn bộ virtual thread của Session chạy xong handleUserLogoutCleanup()
        Session.shutdownExecutor();

        // 5. Dừng shared FightLoopExecutor sau khi mọi session đã rời phòng
        FightLoopExecutor.shutdown();

        // 6. Ghi nốt XP clan còn trong buffer. Phải sau bước 5: trận kết thúc trong lúc logout vẫn còn cộng XP vào buffer.
        if (userAutoSaveService != null) {
            userAutoSaveService.flushPendingClanXp();
        }

        // 7. Đợi Netty EventLoopGroups tắt hẳn
        if (bossGroup != null) {
            bossGroup.shutdownGracefully().syncUninterruptibly();
        }
        if (workerGroup != null) {
            workerGroup.shutdownGracefully().syncUninterruptibly();
        }

        // 8. Đóng DB pool sau khi mọi session và fight loop đã kết thúc
        if (hikariCPManager != null) {
            hikariCPManager.closeDataSource();
        }

        log.info("Server stopped successfully.");
    }

    public boolean canAcceptMoreClients() {
        return serverConfig == null || sessions.size() < serverConfig.getMaxClients();
    }

    public boolean addSession(Session session) {
        if (!canAcceptMoreClients()) {
            log.warn("Max clients reached. Rejecting session: {}", session.getSessionId());
            session.closeChannel();
            return false;
        }
        sessions.put(session.getSessionId(), session);
        return true;
    }

    /**
     * Atomically claims online ownership of {@code userId} for {@code sessionId}.
     *
     * @return {@code null} if claimed successfully, or the existing owner's {@code sessionId}
     *         if another session is currently logged in or flushing logout data to DB.
     */
    public Long tryClaimUser(int userId, long sessionId) {
        return userToSession.putIfAbsent(userId, sessionId);
    }

    /**
     * Releases online ownership of {@code userId} only if currently held by {@code sessionId}.
     */
    public boolean releaseUser(int userId, long sessionId) {
        return userToSession.remove(userId, sessionId);
    }

    public Session getSessionById(long sessionId) {
        return sessions.get(sessionId);
    }

    public void registerUser(User user) {
        if (user != null && user.getSession() != null) {
            userToSession.put(user.getUserId(), user.getSession().getSessionId());
        }
    }

    public int getUserCount() {
        return userToSession.size();
    }

    public void removeSession(Long sessionId) {
        sessions.remove(sessionId);
    }

    public Collection<Session> getSessions() {
        return sessions.values();
    }

    public User getUserByUserId(int userId) {
        Long sessionId = userToSession.get(userId);
        if (sessionId == null) {
            return null;
        }
        Session session = sessions.get(sessionId);
        return session != null ? session.getUser() : null;
    }

    public List<User> findWaitPlayers(int excludedUserId) {
        List<User> result = new ArrayList<>(10);
        for (var entry : userToSession.entrySet()) {
            if (result.size() >= 10) break;
            int userId = entry.getKey();
            if (userId == excludedUserId) continue;

            Long sessionId = entry.getValue();
            if (sessionId == null) continue;

            Session session = sessions.get(sessionId);
            if (session == null) continue;

            User user = session.getUser();
            if (user == null || !user.isLogged()) continue;

            if (user.getState() == UserState.WAITING) {
                result.add(user);
            }
        }
        return result;
    }
}
