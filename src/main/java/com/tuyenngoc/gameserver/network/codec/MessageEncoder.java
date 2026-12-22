package com.tuyenngoc.gameserver.network.codec;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.SessionHandler;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToByteEncoder;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class MessageEncoder extends MessageToByteEncoder<Message> {
    private static final int MAX_UNSIGNED_SHORT = 0xFFFF;

    private final byte[] encryptionKey;
    private int curW;
    @Getter
    @Setter
    private volatile boolean encrypted;

    public MessageEncoder(SessionHandler sessionHandler) {
        this(sessionHandler.getEncryptionKey());
    }

    public MessageEncoder(byte[] encryptionKey) {
        this.encryptionKey = encryptionKey;
    }

    private byte writeKey(byte b) {
        byte result = (byte) ((encryptionKey[curW++] & 0xFF) ^ (b & 0xFF));
        if (curW >= encryptionKey.length) {
            curW = 0;
        }
        return result;
    }

    @Override
    protected void encode(ChannelHandlerContext ctx, Message msg, ByteBuf out) {
        byte[] data = msg.getData();
        byte command = msg.getCommand();
        int size = (data != null) ? data.length : 0;

        if (!encrypted) {
            if (size > MAX_UNSIGNED_SHORT) {
                log.error("Plain message payload too large for cmd {}: {} bytes", command, size);
                throw new IllegalArgumentException("Plain payload exceeds 65535 bytes: " + size);
            }
            out.writeByte(command);
            out.writeShort(size);
            if (size > 0) {
                out.writeBytes(data);
            }
            return;
        }

        // Các lệnh đặc biệt: gửi raw data (4-byte int length), không mã hóa body
        boolean isRawCmd = command == Cmd.GET_BIG_EQUIP_HD
                || command == Cmd.GET_FILEPACK
                || command == Cmd.BG_REQUEST
                || command == Cmd.REQUEST_PLAYER_DATA_ID;

        if (!isRawCmd && size > MAX_UNSIGNED_SHORT) {
            log.error("Encrypted message payload too large for cmd {}: {} bytes", command, size);
            throw new IllegalArgumentException("Payload exceeds 65535 bytes for cmd " + command + ": " + size);
        }

        // Ghi CMD
        out.writeByte(writeKey(command));

        if (isRawCmd) {
            out.writeInt(size);
            if (size > 0) {
                out.writeBytes(data);
            }
        } else {
            // Ghi độ dài
            out.writeByte(writeKey((byte) (size >> 8)));
            out.writeByte(writeKey((byte) (size & 0xFF)));

            if (size > 0) {
                // Mã hóa nội dung
                for (int i = 0; i < size; i++) {
                    out.writeByte(writeKey(data[i]));
                }
            }
        }
    }
}
