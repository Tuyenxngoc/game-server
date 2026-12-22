package com.tuyenngoc.gameserver.fight;

import io.netty.channel.DefaultEventLoopGroup;
import io.netty.channel.EventLoop;
import io.netty.util.concurrent.DefaultThreadFactory;
import lombok.extern.slf4j.Slf4j;

/**
 * Shared Netty {@link DefaultEventLoopGroup} backing all {@link FightManager} instances.
 * <p>
 * Each {@link FightManager} is pinned to one single-threaded {@link EventLoop} via {@link #next()},
 * preserving strict FIFO actor execution and {@link TurnTimer}'s single-thread invariant while
 * capping OS threads to a small fixed pool instead of creating one thread per board.
 */
@Slf4j
public final class FightLoopExecutor {
    private static final int DEFAULT_THREADS = Math.max(2, Runtime.getRuntime().availableProcessors());
    private static final Object LOCK = new Object();

    private static volatile DefaultEventLoopGroup group;

    private FightLoopExecutor() {
    }

    public static EventLoop next() {
        return getOrCreateGroup().next();
    }

    public static int threadCount() {
        return DEFAULT_THREADS;
    }

    public static boolean isRunning() {
        DefaultEventLoopGroup current = group;
        return current != null && !current.isShuttingDown() && !current.isTerminated();
    }

    public static void shutdown() {
        DefaultEventLoopGroup toShutdown;
        synchronized (LOCK) {
            toShutdown = group;
            group = null;
        }
        if (toShutdown != null && !toShutdown.isShuttingDown()) {
            log.info("Shutting down FightLoopExecutor ({} threads)...", DEFAULT_THREADS);
            toShutdown.shutdownGracefully().syncUninterruptibly();
        }
    }

    private static DefaultEventLoopGroup getOrCreateGroup() {
        DefaultEventLoopGroup current = group;
        if (current != null && !current.isShuttingDown()) {
            return current;
        }
        synchronized (LOCK) {
            if (group == null || group.isShuttingDown()) {
                group = new DefaultEventLoopGroup(DEFAULT_THREADS, new DefaultThreadFactory("fight-loop", true));
                log.info("Initialized shared FightLoopExecutor with {} daemon threads.", DEFAULT_THREADS);
            }
            return group;
        }
    }
}
