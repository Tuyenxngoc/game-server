package com.tuyenngoc.gameserver.entity;

import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class UserInventoryOrderTest {

    private List<Message> sentMessages;
    private User user;

    @BeforeEach
    void setUp() {
        sentMessages = new ArrayList<>();
        user = new User(null, new MessageSender(null) {
            @Override
            public void sendTo(User recipient, Message ms) {
                sentMessages.add(ms);
            }
        });
        user.setEquipData(new int[][]{{-1, -1, -1, -1, -1, -1}});
        user.setEquipmentChest(new LinkedHashMap<>());
        user.setSpecialItemChest(new LinkedHashMap<>());
    }

    @Test
    void sendsEquipmentByCharacterThenSetThenType() throws IOException {
        addEquipment(1, 1, 0, 100, 0);
        addEquipment(2, 0, 1, 700, 0);
        addEquipment(3, 0, 0, 700, 0);
        addEquipment(4, 0, 2, 600, 0);
        addEquipment(5, 0, 0, 600, 0);

        assertEquals(List.of(5, 4, 3, 2, 1), sentEquipmentKeys());
    }

    @Test
    void ordersDuplicatesByVipLevelThenKey() throws IOException {
        addEquipment(1, 0, 0, 600, 2);
        addEquipment(4, 0, 0, 600, 0);
        addEquipment(3, 0, 0, 600, 0);

        assertEquals(List.of(3, 4, 1), sentEquipmentKeys());
    }

    @Test
    void sendsSpecialItemsById() throws IOException {
        addSpecialItem(50);
        addSpecialItem(3);
        addSpecialItem(12);

        assertEquals(List.of(3, 12, 50), sentSpecialItemIds());
    }

    private void addEquipment(int key, int characterId, int type, int shopOrder, int vipLevel) {
        Equipment equipment = new Equipment();
        equipment.setCharacterId((byte) characterId);
        equipment.setEquipType((byte) type);
        equipment.setShopOrder(shopOrder);
        equipment.setName("equip-" + key);

        EquipmentChest chest = new EquipmentChest();
        chest.setKey(key);
        chest.setEquipment(equipment);
        chest.setVipLevel((byte) vipLevel);
        chest.setPurchaseDate(LocalDateTime.now());
        chest.setAddPoints(new byte[5]);
        chest.setAddPercents(new byte[5]);
        user.getEquipmentChest().put(key, chest);
    }

    private void addSpecialItem(int id) {
        SpecialItem item = new SpecialItem();
        item.setId((byte) id);
        item.setName("item-" + id);
        item.setDetail("");
        user.getSpecialItemChest().put((byte) id, new SpecialItemChest((short) 1, item));
    }

    private List<Integer> sentEquipmentKeys() throws IOException {
        user.sendInventoryInfo();
        DataInputStream in = read(sentMessages.get(0));
        int count = in.readByte();
        List<Integer> keys = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            keys.add(in.readInt());
            in.readByte();
            in.readByte();
            in.readShort();
            in.readUTF();
            in.skipBytes(in.readByte());
            in.skipBytes(4);
        }
        return keys;
    }

    private List<Integer> sentSpecialItemIds() throws IOException {
        user.sendInventoryInfo();
        DataInputStream in = read(sentMessages.get(1));
        in.readByte();
        int count = in.readByte();
        List<Integer> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add((int) in.readByte());
            in.readShort();
            in.readUTF();
            in.readUTF();
        }
        return ids;
    }

    private DataInputStream read(Message message) {
        return new DataInputStream(new ByteArrayInputStream(message.getData()));
    }
}
