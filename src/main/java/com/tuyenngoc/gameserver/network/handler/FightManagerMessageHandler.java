package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.MapHole;
import com.tuyenngoc.gameserver.fight.MapHoleVerifier;
import com.tuyenngoc.gameserver.fight.TrainingManager;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.FightItemManager;
import com.tuyenngoc.gameserver.server.RoomManager;
import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.util.Utils;
import lombok.extern.slf4j.Slf4j;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;

@Slf4j
public class FightManagerMessageHandler extends BaseMessageHandler {
    private static final int MAX_CROSS_POINTS = 64;

    private final ServerManager serverManager;

    public FightManagerMessageHandler(ServerManager serverManager) {
        super();
        this.serverManager = serverManager;
    }

    public void movePlayer(Session session, Message ms) throws IOException {
        IFightManager fightManager = fm(session);
        if (us(session).getState() != UserState.FIGHTING || fightManager == null) {
            return;
        }

        DataInputStream dis = ms.reader();
        short x = dis.readShort();
        short y = dis.readShort();
        fightManager.handlePlayerMove(us(session).getUserId(), x, y);
    }

    public void handleShot(Session session, Message ms) throws IOException {
        IFightManager fightManager = fm(session);
        if (us(session).getState() != UserState.FIGHTING || fightManager == null) {
            return;
        }
        DataInputStream dis = ms.reader();
        byte bullId = dis.readByte();
        short x = dis.readShort();
        short y = dis.readShort();
        short angle = (short) Utils.clamp(dis.readShort(), -360, 360);
        byte force = (byte) Utils.clamp(dis.readByte(), 1, 30);
        byte force2 = 0;
        if (bullId == 17 || bullId == 19) {
            force2 = (byte) Utils.clamp(dis.readByte(), 1, 30);
        }
        byte numShoot = (byte) Utils.clamp(dis.readByte(), 1, 2);

        fightManager.handlePlayerShoot(us(session).getUserId(), bullId, x, y, angle, force, force2, numShoot);
    }

    /**
     * Parses the accumulated holes reported by the shooter's client ({@link Cmd#CHECK_MAKE_HOLE}) and forwards
     * them to the fight for verification, resync if needed, and ack.
     */
    public void handleCheckMakeHole(Session session, Message ms) throws IOException {
        IFightManager fightManager = fm(session);
        if (us(session).getState() != UserState.FIGHTING || fightManager == null) {
            return;
        }
        List<MapHole> holes = MapHoleVerifier.parseClientHoles(ms.reader());
        fightManager.checkClientHoles(us(session).getUserId(), holes);
    }

    public void handleUseItem(Session session, Message ms) throws IOException {
        IFightManager fightManager = fm(session);
        if (us(session).getState() != UserState.FIGHTING || fightManager == null) {
            return;
        }
        byte itemIndex = ms.reader().readByte();
        if (itemIndex != 100) {
            if (itemIndex < 0 || itemIndex >= FightItemManager.FIGHT_ITEMS.size()) {
                return;
            }

            if (us(session).getItemFightQuantity(itemIndex) < 1) {
                return;
            }
        }
        fightManager.useItem(us(session).getUserId(), itemIndex);
    }

    public void skipTurn(Session session) {
        IFightManager fightManager = fm(session);
        if (us(session).getState() != UserState.FIGHTING || fightManager == null) {
            return;
        }
        fightManager.skipTurn(us(session).getUserId());
    }

    public void updateCoordinates(Session session, Message ms) throws IOException {
        IFightManager fightManager = fm(session);
        if (us(session).getState() != UserState.FIGHTING || fightManager == null) {
            return;
        }
        DataInputStream dis = ms.reader();
        short x = dis.readShort();
        short y = dis.readShort();
        fightManager.updatePlayerCoordinates(us(session).getUserId(), x, y);
    }

    public void handleCheckCross(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        int size = dis.readByte();
        if (size < 0 || size > MAX_CROSS_POINTS) {
            return;
        }
        int[] x = new int[size];
        int[] y = new int[size];
        for (int i = 0; i < size; i++) {
            x[i] = dis.readInt();
            y[i] = dis.readInt();
        }
        // Danh sách tọa độ (x, y) của các điểm nổ / điểm giao cắt đạn lên server.
    }

    public void enterTrainingMap(Session session) throws IOException {
        initializeTrainingManager(session);
        Message ms = new Message(Cmd.TRAINING_MAP);
        DataOutputStream ds = ms.writer();
        ds.writeByte(us(session).getTrainingManager().getMapId());
        ds.flush();
        sendMessage(session, ms);
    }

    public void startTraining(Session session, Message ms) throws IOException {
        byte type = ms.reader().readByte();

        initializeTrainingManager(session);

        if (type == 0) {//Start game
            if (us(session).isNotWaiting()) {
                return;
            }
            if (serverManager.isMaintenanceMode()) {
                messageSender.sendServerMessage(us(session), GameString.MAINTENANCE_CANNOT_START_GAME);
                return;
            }

            us(session).setState(UserState.TRAINING);
            us(session).getTrainingManager().startGame();
        } else {//Out game
            if (us(session).getState() != UserState.TRAINING) {
                return;
            }

            us(session).setState(UserState.WAITING);
            if (us(session).getTrainingManager() != null) {
                us(session).getTrainingManager().stopTraining();
            }
            // Bỏ tham chiếu để giải phóng bản sao map; lần tập sau sẽ tạo mới qua initializeTrainingManager()
            us(session).setTrainingManager(null);

            ms = new Message(Cmd.TRAINING);
            DataOutputStream ds = ms.writer();
            ds.writeByte(1);
            ds.flush();
            sendMessage(session, ms);
        }
    }

    public void trainShooting(Session session, Message ms) throws IOException {
        if (us(session).getState() != UserState.TRAINING || us(session).getTrainingManager() == null) {
            return;
        }

        DataInputStream dis = ms.reader();
        byte bullId = dis.readByte();
        short x = dis.readShort();
        short y = dis.readShort();
        short angle = (short) Utils.clamp(dis.readShort(), -360, 360);
        byte force = (byte) Utils.clamp(dis.readByte(), 1, 30);
        byte force2 = 0;
        if (bullId == 17 || bullId == 19) {
            force2 = (byte) Utils.clamp(dis.readByte(), 1, 30);
        }
        byte numShoot = (byte) Utils.clamp(dis.readByte(), 1, 2);

        us(session).getTrainingManager().handlePlayerShoot(us(session).getUserId(), bullId, x, y, angle, force, force2, numShoot);
    }

    private void initializeTrainingManager(Session session) {
        if (us(session).getTrainingManager() == null) {
            us(session).setTrainingManager(new TrainingManager(us(session), RoomManager.TRAINING_MAP_ID));
        }
    }
}
