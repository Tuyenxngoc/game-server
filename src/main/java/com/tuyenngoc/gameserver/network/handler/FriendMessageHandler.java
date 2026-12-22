package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.dao.UserDAO;
import com.tuyenngoc.gameserver.dto.FriendDTO;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.util.Utils;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Optional;

public class FriendMessageHandler extends BaseMessageHandler {
    private static final int PRICE_CHAT_SERVER = 10_000;

    private final UserDAO userDAO;
    private final ServerManager serverManager;

    public FriendMessageHandler(UserDAO userDAO, ServerManager serverManager) {
        super();
        this.userDAO = userDAO;
        this.serverManager = serverManager;
    }

    public void handleSendMessage(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        int userId = dis.readInt();
        String content = dis.readUTF().trim();
        if (content.isEmpty() || content.length() > 100) {
            return;
        }

        //Neu la admin -> bo qua
        if (userId == 1) {
            return;
        }

        //Neu la nguoi dua tin -> chat The gioi
        if (userId == 2) {
            if (us(session).getXu() < PRICE_CHAT_SERVER) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            us(session).updateXu(-PRICE_CHAT_SERVER);
            messageSender.sendServerInfo(us(session), GameString.createMessageFromSender(us(session).getUsername(), content), true);
            return;
        }

        User receiver = serverManager.getUserByUserId(userId);
        if (receiver == null) {
            messageSender.sendServerMessage(us(session), GameString.INVITE_OFFLINE);
            return;
        }
        messageSender.sendMessageToUser(false, us(session), content, receiver);
    }

    public void handleViewFriendList(Session session) throws IOException {
        Message ms = new Message(Cmd.FRIENDLIST);
        DataOutputStream ds = ms.writer();
        if (!us(session).getFriends().isEmpty()) {
            List<FriendDTO> friends = userDAO.getFriendsList(us(session).getUserId(), us(session).getFriends());
            for (FriendDTO friend : friends) {
                ds.writeInt(friend.getUserId());
                ds.writeUTF(friend.getName());
                ds.writeInt(friend.getXu());
                ds.writeByte(friend.getActiveCharacterId());
                ds.writeShort(friend.getClanId());
                ds.writeByte(friend.getOnline());
                ds.writeByte(friend.getLevel());
                ds.writeByte(friend.getLevelPt());
                for (short i : friend.getData()) {
                    ds.writeShort(i);
                }
            }
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleAddFriend(Session session, Message ms) throws IOException {
        try {
            int id = ms.reader().readInt();
            int status = us(session).addFriend(id, GameConstants.MAX_FRIENDS);
            sendAddFriendMessage(session, status);
        } catch (IOException e) {
            sendAddFriendMessage(session, 1);
        }
    }

    private void sendAddFriendMessage(Session session, int status) throws IOException {
        Message ms = new Message(Cmd.ADD_FRIEND_RESULT);
        DataOutputStream ds = ms.writer();
        ds.writeByte(status);
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleRemoveFriend(Session session, Message ms) throws IOException {
        try {
            int id = ms.reader().readInt();
            us(session).removeFriend(id);
            sendDeleteFriendMessage(session, 0);
        } catch (IOException e) {
            sendDeleteFriendMessage(session, 1);
        }
    }

    private void sendDeleteFriendMessage(Session session, int status) throws IOException {
        Message ms = new Message(Cmd.DELETE_FRIEND_RESULT);
        DataOutputStream ds = ms.writer();
        ds.writeByte(status);
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleFindPlayer(Session session, Message ms) throws IOException {
        String username = ms.reader().readUTF().trim();
        if (username.isEmpty()) {
            messageSender.sendServerMessage(us(session), GameString.FRIEND_ADD_MISSING_NAME);
            return;
        }
        if (Utils.isAlphanumeric(username)) {
            messageSender.sendServerMessage(us(session), GameString.FRIEND_ADD_INVALID_NAME);
            return;
        }
        Optional<Integer> foundUserId = userDAO.findUserIdByUsername(username);
        ms = new Message(Cmd.SEARCH);
        DataOutputStream ds = ms.writer();
        if (foundUserId.isPresent()) {
            ds.writeInt(foundUserId.get());
            ds.writeUTF(username);
        }
        ds.flush();
        sendMessage(session, ms);
    }
}
