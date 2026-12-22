package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.network.codec.MessageDecoder;
import com.tuyenngoc.gameserver.network.codec.MessageEncoder;
import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.service.ConnectionBlockerService;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.socket.SocketChannel;
import io.netty.handler.timeout.IdleStateHandler;

import java.util.concurrent.TimeUnit;

public class NettyServerInitializer extends ChannelInitializer<SocketChannel> {
    private static final int READ_IDLE_TIMEOUT_SECONDS = 180;

    private final ConnectionBlockerService connectionBlockerService;
    private final ServerManager serverManager;

    public NettyServerInitializer() {
        ApplicationContext context = ApplicationContext.getInstance();

        connectionBlockerService = context.getBean(ConnectionBlockerService.class);
        serverManager = context.getBean(ServerManager.class);
    }

    @Override
    protected void initChannel(SocketChannel ch) {
        SessionHandler sessionHandler = new SessionHandler(serverManager);
        MessageDecoder decoder = new MessageDecoder(sessionHandler);
        MessageEncoder encoder = new MessageEncoder(sessionHandler);

        ch.pipeline()
                .addLast("conn-limit", new ConnectionLimitHandler(connectionBlockerService))
                .addLast("idle", new IdleStateHandler(READ_IDLE_TIMEOUT_SECONDS, 0, 0, TimeUnit.SECONDS))
                .addLast("decoder", decoder)
                .addLast("encoder", encoder)
                .addLast("session", sessionHandler);

        sessionHandler.setOnKeyExchangeComplete(() -> {
            decoder.setEncrypted(true);
            encoder.setEncrypted(true);
        });
    }
}
