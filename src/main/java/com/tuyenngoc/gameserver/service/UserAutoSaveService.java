package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.ServerManager;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Periodically persists online {@link User} instances that have unsaved mutations ({@link User#isDirty()}),
 * then flushes clan XP queued by finished matches ({@link ClanService#flushPendingXp()}).
 * Idle users incur zero database writes.
 */
@Slf4j
public class UserAutoSaveService {
    private final Supplier<Collection<User>> onlineUsersSupplier;
    private final UserPersistenceService userPersistenceService;
    private final ClanService clanService;
    private final ScheduledExecutorService scheduler;
    private ScheduledFuture<?> autoSaveTask;

    public UserAutoSaveService(ServerManager serverManager,
                               UserPersistenceService userPersistenceService,
                               ClanService clanService) {
        this(() -> {
            List<User> users = new ArrayList<>();
            for (Session session : serverManager.getSessions()) {
                if (session != null && session.getUser() != null) {
                    users.add(session.getUser());
                }
            }
            return users;
        }, userPersistenceService, clanService);
    }

    UserAutoSaveService(Supplier<Collection<User>> onlineUsersSupplier, UserPersistenceService userPersistenceService) {
        this(onlineUsersSupplier, userPersistenceService, null);
    }

    UserAutoSaveService(Supplier<Collection<User>> onlineUsersSupplier,
                        UserPersistenceService userPersistenceService,
                        ClanService clanService) {
        this.onlineUsersSupplier = onlineUsersSupplier;
        this.userPersistenceService = userPersistenceService;
        this.clanService = clanService;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "user-autosave");
            t.setDaemon(true);
            return t;
        });
    }

    public synchronized void start(int intervalSeconds) {
        if (intervalSeconds <= 0) {
            log.info("UserAutoSaveService disabled (interval={}s).", intervalSeconds);
            return;
        }
        if (autoSaveTask != null && !autoSaveTask.isCancelled()) {
            return;
        }
        autoSaveTask = scheduler.scheduleWithFixedDelay(
                this::runAutoSaveCycle,
                intervalSeconds,
                intervalSeconds,
                TimeUnit.SECONDS);
        log.info("UserAutoSaveService started (interval={}s).", intervalSeconds);
    }

    public int saveDirtyUsers() {
        int savedCount = 0;
        for (User user : onlineUsersSupplier.get()) {
            if (user == null || user.isBot() || !user.isLogged() || !user.isDirty()) {
                continue;
            }
            try {
                if (userPersistenceService.saveIfDirty(user)) {
                    savedCount++;
                }
            } catch (Exception e) {
                log.error("Autosave failed for userId={}: {}", user.getUserId(), e.getMessage(), e);
            }
        }
        return savedCount;
    }

    void runAutoSaveCycle() {
        int savedCount = saveDirtyUsers();
        if (savedCount > 0) {
            log.info("Autosaved {} dirty online user(s).", savedCount);
        }
        flushPendingClanXp();
    }

    /**
     * Writes clan XP queued by finished matches. Called on every autosave cycle and once more on server shutdown.
     */
    public void flushPendingClanXp() {
        if (clanService == null) {
            return;
        }
        try {
            int flushedClans = clanService.flushPendingXp();
            if (flushedClans > 0) {
                log.info("Flushed pending XP of {} clan(s).", flushedClans);
            }
        } catch (Exception e) {
            // Không ném tiếp: ScheduledExecutorService sẽ ngừng hẳn task định kỳ nếu task ném exception,
            // kéo theo autosave user cũng dừng. XP chưa ghi vẫn nằm trong buffer để thử lại chu kỳ sau.
            log.error("Flushing pending clan XP failed: {}", e.getMessage(), e);
        }
    }

    public synchronized void shutdown() {
        if (autoSaveTask != null) {
            autoSaveTask.cancel(false);
            autoSaveTask = null;
        }
        scheduler.shutdownNow();
    }
}
