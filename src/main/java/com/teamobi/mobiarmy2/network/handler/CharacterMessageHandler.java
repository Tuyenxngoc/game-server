package com.teamobi.mobiarmy2.network.handler;

import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.Session;
import com.teamobi.mobiarmy2.server.CharacterManager;

import java.io.DataOutputStream;
import java.io.IOException;

public class CharacterMessageHandler extends BaseMessageHandler {
    public CharacterMessageHandler() {
        super();
    }

    public void handleChoseCharacter(Session session, Message ms) throws IOException {
        byte characterId = ms.reader().readByte();
        if (characterId >= CharacterManager.CHARACTERS.size() || characterId < 0 || !us(session).getOwnedCharacters()[characterId]) {
            return;
        }
        us(session).setActiveCharacterId(characterId);

        ms = new Message(Cmd.CHOOSE_GUN);
        DataOutputStream ds = ms.writer();
        ds.writeInt(us(session).getUserId());
        ds.writeByte(characterId);
        ds.flush();
        sendMessage(session, ms);

        us(session).sendCharacterInfo();
        us(session).sendEquipInfo();
    }

    public void handleAddPoints(Session session, Message ms) throws IOException {
        short[] points = new short[5];
        int totalPoints = 0;
        for (int i = 0; i < points.length; i++) {
            points[i] = ms.reader().readShort();
            if (points[i] < 0) {
                return;
            }
            totalPoints += points[i];
        }
        if (totalPoints <= us(session).getCurrentPoint()) {
            us(session).updatePoints(points, totalPoints);
        }

        us(session).sendCharacterInfo();
    }

    public void handleGetCharacterInfo(Session session) {
        us(session).sendCharacterInfo();
    }
}
