package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.config.ServerConfig;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.util.Utils;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class ResourceMessageHandler extends BaseMessageHandler {
    private final ServerConfig serverConfig;

    public ResourceMessageHandler(ServerConfig serverConfig) {
        super();
        this.serverConfig = serverConfig;
    }

    public void getMoreGame(Session session) throws IOException {
        Message ms = new Message(Cmd.MORE_GAME);
        DataOutputStream ds = ms.writer();
        ds.writeUTF(serverConfig.getDownloadTitle());
        ds.writeUTF(serverConfig.getDownloadInfo());
        ds.writeUTF(serverConfig.getDownloadUrl());
        ds.flush();
        sendMessage(session, ms);
    }

    public void getBigImage(Session session, Message ms) throws IOException {
        int id = ms.reader().readUnsignedByte();
        ms = new Message(Cmd.GET_BIG_IMAGE);
        DataOutputStream ds = ms.writer();
        ds.writeByte(id);
        byte[] file = Utils.getFile(String.format(GameConstants.BIG_IMAGE_PATH, id));
        if (file != null) {
            ds.writeShort(file.length);
            ds.write(file);
        } else {
            ds.writeShort(0);
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void getMaterialIconMessage(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte typeIcon = dis.readByte();
        int iconId = dis.readUnsignedByte();

        byte indexIcon = 0;
        byte[] data = null;
        switch (typeIcon) {
            case 0, 1 -> data = Utils.getFile(String.format(GameConstants.ITEM_ICON_PATH, iconId));
            case 2 -> data = Utils.getFile(String.format(GameConstants.MAP_ICON_PATH, iconId));
            case 3, 4 -> {
                indexIcon = dis.readByte();
                data = Utils.getFile(String.format(GameConstants.ITEM_ICON_PATH, iconId));
            }
        }
        if (data == null) {
            data = new byte[0];
        }

        ms = new Message(Cmd.MATERIAL_ICON);
        DataOutputStream ds = ms.writer();
        ds.writeByte(typeIcon);
        ds.writeByte(iconId);
        ds.writeShort(data.length);
        ds.write(data);
        if (typeIcon == 3 || typeIcon == 4) {
            ds.writeByte(indexIcon);
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void getFilePack(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte type = dis.readByte();
        byte version = dis.readByte();

        switch (type) {
            case 1 -> {
                ms = new Message(Cmd.GET_FILEPACK);
                DataOutputStream ds = ms.writer();
                ds.writeByte(type);
                ds.writeByte(serverConfig.getIconVersion2());
                if (version != serverConfig.getIconVersion2()) {
                    byte[] ab = Utils.getFile(GameConstants.ICON_CACHE_NAME);
                    if (ab == null) {
                        return;
                    }
                    ds.writeShort(ab.length);
                    ds.write(ab);
                }
                ds.flush();
                sendMessage(session, ms);
            }

            case 2 -> {
                ms = new Message(Cmd.GET_FILEPACK);
                DataOutputStream ds = ms.writer();
                ds.writeByte(type);
                ds.writeByte(serverConfig.getValuesVersion2());
                if (version != serverConfig.getValuesVersion2()) {
                    byte[] ab = Utils.getFile(GameConstants.MAP_CACHE_NAME);
                    if (ab == null) {
                        return;
                    }
                    ds.writeShort(ab.length);
                    ds.write(ab);
                }
                ds.flush();
                sendMessage(session, ms);
            }
            case 3 -> {
                ms = new Message(Cmd.GET_FILEPACK);
                DataOutputStream ds = ms.writer();
                ds.writeByte(type);
                ds.writeByte(serverConfig.getPlayerVersion2());
                if (version != serverConfig.getPlayerVersion2()) {
                    byte[] ab = Utils.getFile(GameConstants.PLAYER_CACHE_NAME);
                    if (ab == null) {
                        return;
                    }
                    ds.writeShort(ab.length);
                    ds.write(ab);
                }
                ds.flush();
                sendMessage(session, ms);
            }
            case 4 -> {
                ms = new Message(Cmd.GET_FILEPACK);
                DataOutputStream ds = ms.writer();
                ds.writeByte(type);
                ds.writeByte(serverConfig.getEquipVersion2());
                if (version != serverConfig.getEquipVersion2()) {
                    byte[] ab = Utils.getFile(GameConstants.EQUIP_CACHE_NAME);
                    if (ab == null) {
                        return;
                    }
                    ds.writeInt(ab.length);
                    ds.write(ab);
                }
                ds.flush();
                sendMessage(session, ms);
            }
            case 5 -> {
                ms = new Message(Cmd.GET_FILEPACK);
                DataOutputStream ds = ms.writer();
                ds.writeByte(type);
                ds.writeByte(serverConfig.getLevelCVersion2());
                if (version != serverConfig.getLevelCVersion2()) {
                    byte[] ab = Utils.getFile(GameConstants.LEVEL_CACHE_NAME);
                    if (ab == null) {
                        return;
                    }
                    ds.writeShort(ab.length);
                    ds.write(ab);
                }
                ds.flush();
                sendMessage(session, ms);
            }
            case 6 -> {
                us(session).sendCharacterInfo();
                us(session).sendInventoryInfo();
            }
        }
    }
}
