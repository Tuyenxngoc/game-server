package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.dao.UserDAO;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.fight.bot.BotCommandHandler;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.util.Utils;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Optional;

public class FightWaitMessageHandler extends BaseMessageHandler {
    private final UserDAO userDAO;
    private final ServerManager serverManager;

    public FightWaitMessageHandler(UserDAO userDAO, ServerManager serverManager) {
        super();
        this.userDAO = userDAO;
        this.serverManager = serverManager;
    }

    private static String getFormattedRankDisplay(int rank) {
        if (rank < 10_000) {
            return String.format("Top %s", rank);
        } else if (rank < 100_000) {
            return String.format("Top %s+", Utils.getStringNumber(rank));
        } else {
            return "Top 100k+";
        }
    }

    public void openLuckyGift(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        byte index = ms.reader().readByte();
        fightWait.openGiftBoxAfterFight(us(session).getUserId(), index);
    }

    public void handleChatMessage(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        String message = ms.reader().readUTF().trim();
        if (message.isEmpty() || message.length() > 100) {
            return;
        }
        if (us(session).getState() == UserState.WAIT_FIGHT && BotCommandHandler.tryHandle(us(session).getUserId(), message, fightWait)) {
            return;
        }
        fightWait.chatMessage(us(session).getUserId(), message);
    }

    public void handleKickPlayer(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        int userId = ms.reader().readInt();
        fightWait.kickPlayer(us(session).getUserId(), userId);
    }

    public void setReady(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        boolean ready = ms.reader().readBoolean();
        fightWait.setReady(ready, us(session).getUserId());
    }

    public void handleSetPasswordFightWait(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        String password = ms.reader().readUTF().trim();
        if (password.isEmpty() || password.length() > 10 || Utils.isAlphanumeric(password)) {
            return;
        }
        fightWait.setPassRoom(password, us(session).getUserId());
    }

    public void handleSetMoneyFightWait(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        int xu = ms.reader().readInt();
        if (xu < 0) {
            return;
        }
        fightWait.setMoney(xu, us(session).getUserId());
    }

    public void handleStartGame(Session session) {
        FightWait fightWait = fw(session);
        if (us(session).getState() != UserState.WAIT_FIGHT || fightWait == null) {
            return;
        }
        if (serverManager.isMaintenanceMode()) {
            messageSender.sendServerMessage(us(session), GameString.MAINTENANCE_CANNOT_START_GAME);
            return;
        }
        fightWait.startGame(us(session).getUserId());
    }

    public void handleSetFightWaitName(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        String name = ms.reader().readUTF().trim();
        if (name.isEmpty() || name.length() > 20 || Utils.isAlphanumeric(name)) {
            return;
        }
        fightWait.setRoomName(us(session).getUserId(), name);
    }

    public void handleSetMaxPlayerFightWait(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        byte maxPlayers = ms.reader().readByte();
        fightWait.setMaxPlayers(us(session).getUserId(), maxPlayers);
    }

    public void handleChoseItemFight(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        DataInputStream dis = ms.reader();
        byte[] items = new byte[8];

        for (int i = 0; i < items.length; i++) {
            byte index = dis.readByte();
            if (us(session).getItemFightQuantity(index) > 0) {
                items[i] = index;
            } else {
                items[i] = -1;
            }
        }
        fightWait.setItems(us(session).getUserId(), items);
    }

    public void handleChangeTeam(Session session) {
        FightWait fightWait = fw(session);
        if (us(session).getState() != UserState.WAIT_FIGHT || fightWait == null) {
            return;
        }
        fightWait.changeTeam(us(session));
    }

    public void handleSelectMap(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        byte mapId = ms.reader().readByte();
        fightWait.setMap(us(session).getUserId(), mapId);
    }

    public void handleFindPlayerWait(Session session, Message ms) throws IOException {
        FightWait fightWait = fw(session);
        if (fightWait == null) {
            return;
        }
        DataInputStream dis = ms.reader();
        boolean find = dis.readBoolean();
        if (find) {
            fightWait.findPlayer(us(session).getUserId());
        } else {
            int userId = dis.readInt();
            fightWait.inviteToRoom(us(session).getUserId(), userId);
        }
    }

    public void handleGetFlayerDetail(Session session, Message ms) throws IOException {
        int userId = ms.reader().readInt();
        User us = null;
        if (userId == us(session).getUserId()) {
            us = us(session);
        } else if (fw(session) != null) {
            us = fw(session).getUserByUserId(userId);
        }
        ms = new Message(Cmd.PLAYER_DETAIL);
        DataOutputStream ds = ms.writer();
        if (us == null) {
            ds.writeInt(-1);
        } else {
            String rankDisplayText = GameString.NO_RANKING;
            if (us.getRank() == 0) {
                Optional<Integer> userRankOptional = userDAO.getUserRankByCup(us.getCup());
                if (userRankOptional.isPresent()) {
                    us.setRank(userRankOptional.get());

                    rankDisplayText = getFormattedRankDisplay(us.getRank());
                }
            } else {
                rankDisplayText = getFormattedRankDisplay(us.getRank());
            }

            ds.writeInt(us.getUserId());
            ds.writeUTF(us.getUsername());
            ds.writeInt(us.getXu());
            ds.writeByte(us.getCurrentLevel());
            ds.writeByte(us.getCurrentLevelPercent());
            ds.writeInt(us.getLuong());
            ds.writeInt(us.getCurrentXp());
            ds.writeInt(us.getCurrentRequiredXp());
            ds.writeInt(us.getCup());
            ds.writeUTF(rankDisplayText);
        }
        ds.flush();
        sendMessage(session, ms);
    }
}
