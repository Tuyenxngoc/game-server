package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.entity.Room;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.RoomManager;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

public class RoomMessageHandler extends BaseMessageHandler {
    private static final int REJOIN_COOLDOWN_MS = 3000;

    private final RoomManager roomManager;

    public RoomMessageHandler(RoomManager roomManager) {
        super();
        this.roomManager = roomManager;
    }

    public void sendRoomName(Session session) throws IOException {
        String[] names = RoomManager.BOSS_ROOM_NAME;
        int startMapBoss = roomManager.getStartMapBoss();
        Message ms = new Message(Cmd.CHANGE_ROOM_NAME);
        DataOutputStream ds = ms.writer();
        ds.writeByte(names.length);
        for (int i = 0; i < names.length; i++) {
            ds.writeByte(startMapBoss + i);
            ds.writeUTF(String.format("Phòng %d: %s", startMapBoss + i, names[i]));
            ds.writeByte(5);
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleSendRoomList(Session session) throws IOException {
        if (us(session).isNotWaiting()) {
            return;
        }
        Message ms = new Message(Cmd.ROOM_LIST);
        DataOutputStream ds = ms.writer();
        for (Room room : roomManager.getRooms()) {
            ds.writeByte(room.getIndex());
            ds.writeByte(room.getStatus());
            ds.writeByte(room.getFightWaitsAvailable());
            ds.writeByte(room.getType());
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleEnteringRoom(Session session, Message ms) throws IOException {
        if (us(session).isNotWaiting()) {
            return;
        }
        Room[] rooms = roomManager.getRooms();
        byte roomNumber = ms.reader().readByte();
        if (roomNumber < 0 || roomNumber >= rooms.length) {
            return;
        }
        Room room = rooms[roomNumber];
        if (room.getType() == 6 && !us(session).hasClan()) {
            messageSender.sendServerMessage(us(session), GameString.NO_CLAN_MEMBERSHIP);
            return;
        }
        ms = new Message(Cmd.BOARD_LIST);
        DataOutputStream ds = ms.writer();
        ds.writeByte(roomNumber);
        for (FightWait fightWait : room.getFightWaits()) {
            if (fightWait.isFightWaitInvalid()) {
                continue;
            }
            ds.writeByte(fightWait.getId());
            ds.writeByte(fightWait.getNumPlayers());
            ds.writeByte(fightWait.getMaxSetPlayers());
            ds.writeBoolean(fightWait.isPassSet());
            ds.writeInt(fightWait.getMoney());
            ds.writeBoolean(fightWait.isStarted());
            ds.writeUTF(fightWait.getName());
            ds.writeByte(fightWait.getRoom().getIconType());
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleJoinBoard(Session session, Message ms) throws IOException {
        if (us(session).isNotWaiting()) {
            return;
        }

        long timeRemaining = REJOIN_COOLDOWN_MS - (System.currentTimeMillis() - session.getTimeSinceLeftRoom());
        if (timeRemaining > 0) {
            messageSender.sendServerMessage(us(session), GameString.createJoinAreaErrorMessage((int) (timeRemaining / 1000) + 1));
            return;
        }

        Room[] rooms = roomManager.getRooms();
        DataInputStream dis = ms.reader();
        byte roomNumber = dis.readByte();
        byte areaNumber = dis.readByte();
        String password = dis.readUTF().trim();
        if (roomNumber < 0 || roomNumber >= rooms.length) {
            return;
        }
        FightWait[] fightWaits = rooms[roomNumber].getFightWaits();
        if (areaNumber < 0 || areaNumber >= fightWaits.length) {
            return;
        }
        FightWait fightWait = fightWaits[areaNumber];
        if (fightWait.isPassSet() && !fightWait.getPassword().equals(password)) {
            messageSender.sendServerMessage(us(session), GameString.AREA_INCORRECT_PASSWORD);
            return;
        }
        fightWait.addUser(us(session));
    }

    public void handleLeaveBoard(Session session) {
        FightWait fightWait = fw(session);
        if ((us(session).getState() != UserState.WAIT_FIGHT && us(session).getState() != UserState.FIGHTING) || fightWait == null) {
            return;
        }
        fightWait.leaveTeam(us(session).getUserId());

        session.setTimeSinceLeftRoom(System.currentTimeMillis());
    }

    public void handleJoinAnyBoard(Session session, Message ms) throws IOException {
        if (us(session).isNotWaiting()) {
            return;
        }

        int type = ms.reader().readByte();

        FightWait fightWait = roomManager.findRandomFightWait(type, us(session).getXu());

        if (fightWait == null) {
            messageSender.sendMoneyErrorMessage(us(session), GameString.AREA_NOT_FOUND);
        } else {
            fightWait.sendInfo(us(session));
            fightWait.addUser(us(session));
        }
    }
}
