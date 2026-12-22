package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.dto.*;
import com.tuyenngoc.gameserver.entity.ClanItemShop;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.CacheManager;
import com.tuyenngoc.gameserver.server.ClanItemManager;
import com.tuyenngoc.gameserver.service.ClanService;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

public class ClanMessageHandler extends BaseMessageHandler {
    private static final int MIN_XU_CONTRIBUTE_CLAN = 1000;

    private final ClanService clanService;

    public ClanMessageHandler(ClanService clanService) {
        super();
        this.clanService = clanService;
    }

    public void contributeToClan(Session session, Message ms) throws IOException {
        if (us(session).isNotWaiting()) {
            return;
        }
        if (!us(session).hasClan()) {
            return;
        }

        DataInputStream dis = ms.reader();
        byte type = dis.readByte();
        int quantity = dis.readInt();

        if (quantity <= 0) {
            return;
        }

        if (type == 0) {
            if (quantity > us(session).getXu()) {
                return;
            }

            if (quantity < MIN_XU_CONTRIBUTE_CLAN) {
                messageSender.sendServerMessage(us(session), GameString.createClanContributionMinXuMessage(MIN_XU_CONTRIBUTE_CLAN));
                return;
            }

            if (clanService.contributeToClan(us(session), quantity, true)) {
                sendUpdateClanMoney(session, us(session).getClanId());
                messageSender.sendServerMessage(us(session), GameString.CONTRIBUTION_SUCCESS);
            } else {
                messageSender.sendServerMessage(us(session), GameString.SERVER_ERROR);
            }
        } else if (type == 1) {
            if (quantity > us(session).getLuong()) {
                return;
            }

            if (clanService.contributeToClan(us(session), quantity, false)) {
                sendUpdateClanMoney(session, us(session).getClanId());
                messageSender.sendServerMessage(us(session), GameString.CONTRIBUTION_SUCCESS);
            } else {
                messageSender.sendServerMessage(us(session), GameString.SERVER_ERROR);
            }
        }
    }

    private void sendUpdateClanMoney(Session session, short clanId) throws IOException {
        int[] money = clanService.getClanMoney(clanId);
        Message ms = new Message(Cmd.UPDATE_CLANMONEY);
        DataOutputStream ds = ms.writer();
        ds.writeInt(money[0]);
        ds.writeInt(money[1]);
        ds.flush();
        sendMessage(session, ms);
    }

    public void handlePurchaseClanItem(Session session, Message ms) throws IOException {
        if (!us(session).hasClan()) {
            messageSender.sendServerMessage(us(session), GameString.NO_CLAN_MEMBERSHIP);
            return;
        }
        DataInputStream dis = ms.reader();
        byte type = dis.readByte();
        if (type == 0) {
            sendClanShop(session);
        } else if (type == 1) {
            byte unit = dis.readByte();
            byte itemId = dis.readByte();
            buyClanShop(session, unit, itemId);
        }
    }

    private void buyClanShop(Session session, byte unit, byte itemId) {
        ClanItemShop clanItemShop = ClanItemManager.getItemClanById(itemId);

        if (clanItemShop == null || clanItemShop.getOnSale() != 1) {
            return;
        }

        boolean isBuyXu;
        if (unit == 0) { // Xu
            if (clanItemShop.getXu() <= 0) {
                return;
            }
            isBuyXu = true;
        } else if (unit == 1) { // Lượng
            if (clanItemShop.getLuong() <= 0) {
                return;
            }
            isBuyXu = false;
        } else {
            return;
        }

        ClanService.PurchaseClanItemResult result = clanService.purchaseClanItem(
                us(session).getClanId(), us(session).getUserId(), clanItemShop, isBuyXu
        );
        switch (result) {
            case SUCCESS -> messageSender.sendServerMessage(us(session), GameString.PURCHASE_SUCCESS);
            case CLAN_NOT_FOUND -> messageSender.sendServerMessage(us(session), GameString.CLAN_NOT_FOUND);
            case NOT_AUTHORIZED -> messageSender.sendServerMessage(us(session), GameString.CLAN_NOT_AUTHORIZED);
            case LEVEL_INSUFFICIENT -> messageSender.sendServerMessage(us(session), GameString.CLAN_LEVEL_INSUFFICIENT);
            case NOT_ENOUGH_XU -> messageSender.sendServerMessage(us(session), GameString.CLAN_NOT_ENOUGH_XU);
            case NOT_ENOUGH_LUONG -> messageSender.sendServerMessage(us(session), GameString.CLAN_NOT_ENOUGH_LUONG);
            case ERROR -> messageSender.sendServerMessage(us(session), GameString.SERVER_ERROR);
        }
    }

    private void sendClanShop(Session session) throws IOException {
        Message ms = CacheManager.cachedClanItemShop;
        if (ms != null) {
            sendMessage(session, ms);
            return;
        }

        List<ClanItemShop> onSaleItems = ClanItemManager.CLAN_ITEM_MAP.values().stream()
                .filter(item -> item != null && item.getOnSale() == 1)
                .collect(Collectors.toList());

        ms = new Message(Cmd.SHOP_BIETDOI);
        DataOutputStream ds = ms.writer();
        ds.writeByte(onSaleItems.size());
        for (ClanItemShop clanItemShop : onSaleItems) {
            ds.writeByte(clanItemShop.getId());
            ds.writeUTF(clanItemShop.getName());
            ds.writeInt(clanItemShop.getXu());
            ds.writeInt(clanItemShop.getLuong());
            ds.writeByte(clanItemShop.getTime());
            ds.writeByte(clanItemShop.getLevel());
        }
        ds.flush();

        CacheManager.cachedClanItemShop = ms;

        sendMessage(session, ms);
    }

    public void getTopClan(Session session, Message ms) throws IOException {
        byte requestedPage = ms.reader().readByte();

        TopClanResultDTO result = clanService.getTopClan(requestedPage);
        byte page = result.getPage();
        List<ClanDTO> topClan = result.getClans();

        ms = new Message(Cmd.TOP_CLAN);
        DataOutputStream ds = ms.writer();
        ds.writeByte(page);
        for (int i = 0; i < topClan.size(); i++) {
            ClanDTO clan = topClan.get(i);
            ds.writeShort(clan.getClanId());
            ds.writeUTF(String.format("#%d: %s", page * 10 + i + 1, clan.getName()));
            ds.writeByte(clan.getMemberCount());
            ds.writeByte(clan.getMaxMemberCount());
            ds.writeUTF(clan.getMasterName());
            ds.writeInt(clan.getXu());
            ds.writeInt(clan.getLuong());
            ds.writeInt(clan.getCup());
            ds.writeByte(clan.getLevel());
            ds.writeByte(clan.getLevelPercentage());
            ds.writeUTF(clan.getDescription());
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void getClanMember(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte requestedPage = dis.readByte();
        short clanId = dis.readShort();

        ClanMembersResultDTO result = clanService.getClanMembers(clanId, requestedPage);
        if (result == null) {
            return;// not found or invalid
        }
        byte page = result.getPage();
        List<ClanMemDTO> clanMemDTO = result.getMembers();

        ms = new Message(Cmd.CLAN_MEMBER);
        DataOutputStream ds = ms.writer();
        ds.writeByte(page);
        ds.writeUTF("BIỆT ĐỘI");
        for (ClanMemDTO memClan : clanMemDTO) {
            ds.writeInt(memClan.getUserId());
            ds.writeUTF(memClan.getUsername());
            ds.writeInt(memClan.getPoint());
            ds.writeByte(memClan.getActiveCharacter());
            ds.writeByte(memClan.getOnline());
            ds.writeByte(memClan.getLevel());
            ds.writeByte(memClan.getLevelPt());
            ds.writeByte(memClan.getIndex());
            ds.writeInt(memClan.getCup());
            for (int j = 0; j < 5; j++) {
                ds.writeShort(memClan.getDataEquip()[j]);
            }
            ds.writeUTF(memClan.getContributeText());
            ds.writeUTF(memClan.getContributeCount());
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void getClanIcon(Session session, Message ms) throws IOException {
        short clanId = ms.reader().readShort();
        byte[] data = clanService.getClanIconBytes(clanId);
        if (data == null) {
            return;
        }
        ms = new Message(Cmd.CLAN_ICON);
        DataOutputStream ds = ms.writer();
        ds.writeShort(clanId);
        ds.writeShort(data.length);
        ds.write(data);
        ds.flush();
        sendMessage(session, ms);
    }

    public void getInfoClan(Session session, Message ms) throws IOException {
        short clanId = ms.reader().readShort();
        ClanInfoDTO clanDetails = clanService.getClanInfo(clanId);
        if (clanDetails == null) {
            messageSender.sendServerMessage(us(session), GameString.CLAN_NOT_FOUND);
            return;
        }
        ms = new Message(Cmd.CLAN_INFO);
        DataOutputStream ds = ms.writer();
        ds.writeShort(clanDetails.getClanId());
        ds.writeUTF(clanDetails.getName());
        ds.writeByte(clanDetails.getMemberCount());
        ds.writeByte(clanDetails.getMaxMemberCount());
        ds.writeUTF(clanDetails.getMasterName());
        ds.writeInt(clanDetails.getXu());
        ds.writeInt(clanDetails.getLuong());
        ds.writeInt(clanDetails.getCup());
        ds.writeInt(clanDetails.getExp());
        ds.writeInt(clanDetails.getXpUpLevel());
        ds.writeByte(clanDetails.getLevel());
        ds.writeByte(clanDetails.getLevelPercentage());
        ds.writeUTF(clanDetails.getDescription());
        ds.writeUTF(clanDetails.getCreatedDate());
        ds.writeByte(clanDetails.getItems().size());
        for (ClanItemDTO item : clanDetails.getItems()) {
            ds.writeUTF(item.getName());
            ds.writeInt(item.getTime());
        }
        ds.flush();
        sendMessage(session, ms);
    }
}
