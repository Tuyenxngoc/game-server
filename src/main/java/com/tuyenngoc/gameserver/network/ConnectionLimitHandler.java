package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.service.ConnectionBlockerService;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import lombok.extern.slf4j.Slf4j;

import java.net.InetSocketAddress;
import java.net.SocketAddress;

@Slf4j
public class ConnectionLimitHandler extends ChannelInboundHandlerAdapter {
    private final ConnectionBlockerService connectionBlockerService;
    private String clientIp;
    private boolean counted;

    public ConnectionLimitHandler(ConnectionBlockerService connectionBlockerService) {
        this.connectionBlockerService = connectionBlockerService;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        SocketAddress remoteAddress = ctx.channel().remoteAddress();
        if (remoteAddress instanceof InetSocketAddress inet) {
            clientIp = inet.getAddress().getHostAddress();
            if (!connectionBlockerService.tryIncrementConnection(clientIp)) {
                log.warn("Connection from IP {} rejected: too many connections", clientIp);
                ctx.close();
                return;
            }
            counted = true;
        }

        super.channelActive(ctx);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) throws Exception {
        if (counted && clientIp != null) {
            counted = false;
            connectionBlockerService.decrementConnection(clientIp);
        }

        super.channelInactive(ctx);
    }
}
