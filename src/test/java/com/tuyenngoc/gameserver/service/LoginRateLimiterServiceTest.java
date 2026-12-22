package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.config.ServerConfig;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.dao.AccountDAO;
import com.tuyenngoc.gameserver.dto.AccountDTO;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.network.handler.AuthMessageHandler;
import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.service.LoginRateLimiterService;
import io.netty.channel.embedded.EmbeddedChannel;
import org.junit.jupiter.api.Test;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class LoginRateLimiterServiceTest {

    @Test
    void blocksUsernameAfterMaxFailedAttemptsAndExpires() {
        AtomicLong now = new AtomicLong(1_000_000L);
        LoginRateLimiterService limiter = new LoginRateLimiterService(now::get);

        for (int i = 1; i < LoginRateLimiterService.MAX_FAILED_ATTEMPTS_PER_USER; i++) {
            assertFalse(limiter.recordLoginFailure("10.0.0.1", "player1"));
            assertEquals(0L, limiter.getLoginBlockRemainingSeconds("10.0.0.1", "player1"));
        }

        assertTrue(limiter.recordLoginFailure("10.0.0.1", "player1"));
        assertEquals(15L, limiter.getLoginBlockRemainingSeconds("10.0.0.1", "player1"));

        // Sub-second remaining should round up to 1s (not 0)
        now.addAndGet(14_500L);
        assertEquals(1L, limiter.getLoginBlockRemainingSeconds("10.0.0.1", "player1"));

        // Once expired, block lifts
        now.addAndGet(500L);
        assertEquals(0L, limiter.getLoginBlockRemainingSeconds("10.0.0.1", "player1"));
    }

    @Test
    void blocksIpAcrossMultipleUsernames() {
        AtomicLong now = new AtomicLong(2_000_000L);
        LoginRateLimiterService limiter = new LoginRateLimiterService(now::get);

        for (int i = 1; i < LoginRateLimiterService.MAX_FAILED_ATTEMPTS_PER_IP; i++) {
            assertFalse(limiter.recordLoginFailure("192.168.1.99", "user" + i));
        }

        assertTrue(limiter.recordLoginFailure("192.168.1.99", "user10"));
        assertEquals(30L, limiter.getLoginBlockRemainingSeconds("192.168.1.99", "brandnewuser"));
        assertEquals(0L, limiter.getLoginBlockRemainingSeconds("192.168.1.100", "brandnewuser"));
    }

    @Test
    void clearLoginFailuresResetsCounterAfterSuccessfulLogin() {
        AtomicLong now = new AtomicLong(3_000_000L);
        LoginRateLimiterService limiter = new LoginRateLimiterService(now::get);

        for (int i = 0; i < LoginRateLimiterService.MAX_FAILED_ATTEMPTS_PER_USER - 1; i++) {
            assertFalse(limiter.recordLoginFailure("10.0.0.2", "player2"));
        }
        limiter.clearLoginFailures("10.0.0.2", "player2");

        // Next failure starts fresh instead of triggering immediate block
        assertFalse(limiter.recordLoginFailure("10.0.0.2", "player2"));
        assertEquals(0L, limiter.getLoginBlockRemainingSeconds("10.0.0.2", "player2"));
    }

    @Test
    void authHandlerClosesChannelOnThresholdAndSkipsDbWhileBlocked() throws Exception {
        AtomicLong now = new AtomicLong(4_000_000L);
        LoginRateLimiterService limiter = new LoginRateLimiterService(now::get);
        AtomicInteger daoCalls = new AtomicInteger(0);

        AccountDAO countingDao = new AccountDAO(null) {
            @Override
            public AccountDTO findByUsernameAndPassword(String username, String password) {
                daoCalls.incrementAndGet();
                return null;
            }
        };

        ServerConfig config = new ServerConfig();
        config.setMaxClients(100);
        ServerManager serverManager = new ServerManager(config, null, null, null, null);
        MessageSender sender = new MessageSender(serverManager);
        ApplicationContext.getInstance().registerBean(MessageSender.class, sender);

        AuthMessageHandler handler = new AuthMessageHandler(
                limiter, null, countingDao, null, null, config, serverManager, null, null
        );

        EmbeddedChannel channel = new EmbeddedChannel();
        try {
            Session session = new Session(1L, channel, null, 16);
            for (int i = 0; i < LoginRateLimiterService.MAX_FAILED_ATTEMPTS_PER_USER; i++) {
                handler.handleLogin(session, createLoginMessage("victim", "wrongpass"));
            }

            assertEquals(LoginRateLimiterService.MAX_FAILED_ATTEMPTS_PER_USER, daoCalls.get());
            assertFalse(channel.isActive(), "Channel must be closed once failed-login threshold is reached");

            // Subsequent attempt on a fresh session must be rejected BEFORE touching AccountDAO
            EmbeddedChannel channel2 = new EmbeddedChannel();
            try {
                Session session2 = new Session(2L, channel2, null, 16);
                handler.handleLogin(session2, createLoginMessage("victim", "wrongpass"));
                assertEquals(LoginRateLimiterService.MAX_FAILED_ATTEMPTS_PER_USER, daoCalls.get(),
                        "Blocked login must not hit AccountDAO / BCrypt");
            } finally {
                channel2.finishAndReleaseAll();
            }
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    private static Message createLoginMessage(String username, String password) throws IOException {
        Message ms = new Message(Cmd.LOGIN);
        DataOutputStream ds = ms.writer();
        ds.writeUTF(username);
        ds.writeUTF(password);
        ds.writeUTF("2.3.0");
        ds.flush();
        return new Message(Cmd.LOGIN, ms.getData());
    }
}
