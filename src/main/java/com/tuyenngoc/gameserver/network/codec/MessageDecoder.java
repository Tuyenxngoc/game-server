package com.tuyenngoc.gameserver.network.codec;

import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.SessionHandler;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.ByteToMessageDecoder;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

@Slf4j
public class MessageDecoder extends ByteToMessageDecoder {
    private final byte[] encryptionKey;
    private int curR;
    @Getter
    @Setter
    private volatile boolean encrypted;

    public MessageDecoder(SessionHandler sessionHandler) {
        this(sessionHandler.getEncryptionKey());
    }

    public MessageDecoder(byte[] encryptionKey) {
        this.encryptionKey = encryptionKey;
    }

    private byte readKey(byte b) {
        byte result = (byte) ((encryptionKey[curR++] & 0xFF) ^ (b & 0xFF));
        if (curR >= encryptionKey.length) {
            curR = 0;
        }
        return result;
    }

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        // Header tối thiểu = 3 bytes (cmd + size)
        if (in.readableBytes() < 3) {
            return;
        }

        in.markReaderIndex();

        if (!encrypted) {
            byte cmd = in.readByte();
            int size = in.readUnsignedShort();
            if (in.readableBytes() < size) {
                in.resetReaderIndex();
                return;
            }
            byte[] data = new byte[size];
            in.readBytes(data);
            out.add(new Message(cmd, data));
            return;
        }

        int startCurR = curR;

        // Đọc CMD
        byte cmd = readKey(in.readByte());

        // Độ dài (2 bytes)
        byte b1 = in.readByte();
        byte b2 = in.readByte();
        int size = ((readKey(b1) & 0xFF) << 8) | (readKey(b2) & 0xFF);

        // Chưa đủ dữ liệu cho body → chờ thêm
        if (in.readableBytes() < size) {
            in.resetReaderIndex();
            curR = startCurR;
            return;
        }

        // Đọc và giải mã body
        byte[] data = new byte[size];
        in.readBytes(data);
        for (int i = 0; i < data.length; i++) {
            data[i] = readKey(data[i]);
        }

        // Thêm vào pipeline
        out.add(new Message(cmd, data));
    }
}
