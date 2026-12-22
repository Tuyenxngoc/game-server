package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.Formula;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.FormulaManager;
import com.tuyenngoc.gameserver.util.RandomUtil;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class FormulaMessageHandler extends BaseMessageHandler {
    public FormulaMessageHandler() {
        super();
    }

    public FormulaMessageHandler(MessageSender messageSender) {
        super(messageSender);
    }

    public void handleMergeEquipments(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte id = dis.readByte();
        byte action = dis.readByte();
        if (action == 1) {
            sendFormulaInfo(session, id);
        } else if (action == 2) {
            byte level = dis.readByte();
            processFormulaCrafting(session, id, level);
        }
    }

    private void sendFormulaInfo(Session session, byte id) throws IOException {
        User user = us(session);
        if (user == null) {
            return;
        }
        Map<Byte, List<Formula>> formulaMap = FormulaManager.FORMULAS.get(id);
        if (formulaMap == null) {
            return;
        }
        List<Formula> formulaEntries = formulaMap.get(user.getActiveCharacterId());
        if (formulaEntries == null) {
            return;
        }
        Message ms = new Message(Cmd.FOMULA);
        DataOutputStream ds = ms.writer();
        ds.writeByte(1);
        ds.writeByte(id);
        ds.writeByte(formulaEntries.size());
        for (Formula formula : formulaEntries) {
            boolean hasRequiredItem = true;
            boolean hasRequiredEquip = formula.getRequiredEquip() != null
                    && user.hasEquipment(formula.getRequiredEquip().getEquipmentId(), formula.getLevel());
            boolean hasRequiredLevel = user.getCurrentLevel() >= formula.getLevelRequired();

            ds.writeByte(formula.getResultEquip().getEquipIndex());
            ds.writeUTF("%s cấp %d".formatted(formula.getResultEquip().getName(), (formula.getLevel() + 1)));
            ds.writeByte(formula.getLevelRequired());
            ds.writeByte(formula.getCharacterId());
            ds.writeByte(formula.getEquipType());
            ds.writeByte(formula.getRequiredItems().size());
            for (SpecialItemChest item : formula.getRequiredItems()) {
                short itemCountInInventory = user.getInventorySpecialItemCount(item.getItem().getId());
                ds.writeByte(item.getItem().getId());
                ds.writeUTF(item.getItem().getName());
                ds.writeByte(item.getQuantity());
                if (itemCountInInventory < item.getQuantity()) {
                    hasRequiredItem = false;
                    ds.writeByte(itemCountInInventory);
                } else {
                    ds.writeByte(item.getQuantity());
                }
            }
            ds.writeByte(formula.getRequiredEquip().getEquipIndex());
            ds.writeUTF(formula.getRequiredEquip().getName());
            ds.writeByte(formula.getLevel());
            ds.writeBoolean(hasRequiredEquip);
            ds.writeBoolean(hasRequiredEquip && hasRequiredItem && hasRequiredLevel);
            ds.writeByte(formula.getDetails().length);
            for (String detail : formula.getDetails()) {
                ds.writeUTF(detail);
            }
        }
        ds.flush();
        sendMessage(session, ms);
    }

    private void processFormulaCrafting(Session session, byte id, byte level) throws IOException {
        User user = us(session);
        if (user == null) {
            return;
        }
        Map<Byte, List<Formula>> formulaMap = FormulaManager.FORMULAS.get(id);
        if (formulaMap == null) {
            return;
        }

        boolean crafted = false;
        boolean invalidFormula = false;

        synchronized (user) {
            List<Formula> formulas = formulaMap.get(user.getActiveCharacterId());
            if (formulas == null || level < 0 || level >= formulas.size()) {
                invalidFormula = true;
            } else {
                Formula formula = formulas.get(level);
                if (formula == null
                        || formula.getRequiredEquip() == null
                        || formula.getResultEquip() == null
                        || formula.getMaterial() == null) {
                    invalidFormula = true;
                } else if (user.getCurrentLevel() >= formula.getLevelRequired()) {
                    // Kiểm tra có trang bị yêu cầu không (định danh theo equipmentId + vipLevel)
                    EquipmentChest requiredEquip = user.getEquipment(
                            formula.getRequiredEquip().getEquipmentId(),
                            formula.getLevel()
                    );
                    if (requiredEquip != null) {
                        // Gộp tổng số lượng vật phẩm yêu cầu theo itemId
                        Map<Byte, Integer> requiredCounts = new LinkedHashMap<>();
                        Map<Byte, SpecialItem> itemTemplates = new HashMap<>();
                        boolean validItems = true;
                        for (SpecialItemChest item : formula.getRequiredItems()) {
                            if (item == null || item.getItem() == null || item.getQuantity() <= 0) {
                                validItems = false;
                                break;
                            }
                            byte itemId = item.getItem().getId();
                            requiredCounts.merge(itemId, (int) item.getQuantity(), Integer::sum);
                            itemTemplates.putIfAbsent(itemId, item.getItem());
                        }

                        if (validItems) {
                            // Kiểm tra có công thức (tính gộp nếu trùng requiredItems) hoặc đủ xu không
                            byte materialId = formula.getMaterial().getId();
                            int materialTotalNeeded = requiredCounts.getOrDefault(materialId, 0) + 1;
                            boolean hasMaterial = user.getInventorySpecialItemCount(materialId) >= materialTotalNeeded;
                            int materialPriceXu = formula.getMaterial().getPriceXu();

                            if (hasMaterial || (materialPriceXu > 0 && user.getXu() >= materialPriceXu)) {
                                if (hasMaterial) {
                                    requiredCounts.put(materialId, materialTotalNeeded);
                                    itemTemplates.putIfAbsent(materialId, formula.getMaterial());
                                }

                                // Kiểm tra đủ tổng số lượng từng vật phẩm trong rương
                                List<SpecialItemChest> itemsToRemove = new ArrayList<>(requiredCounts.size());
                                boolean hasAllItems = true;
                                for (Map.Entry<Byte, Integer> entry : requiredCounts.entrySet()) {
                                    int neededQty = entry.getValue();
                                    if (neededQty > Short.MAX_VALUE
                                            || user.getInventorySpecialItemCount(entry.getKey()) < neededQty) {
                                        hasAllItems = false;
                                        break;
                                    }
                                    itemsToRemove.add(new SpecialItemChest((short) neededQty, itemTemplates.get(entry.getKey())));
                                }

                                // Khởi tạo trang bị mới và random chỉ số TRƯỚC khi trừ xu và nguyên liệu
                                if (hasAllItems && hasValidStatRanges(formula)) {
                                    byte[] addPoints = new byte[5];
                                    byte[] addPercents = new byte[5];
                                    for (int i = 0; i < 5; i++) {
                                        addPoints[i] = (byte) RandomUtil.nextInt(formula.getAddPointsMin()[i], formula.getAddPointsMax()[i]);
                                        addPercents[i] = (byte) RandomUtil.nextInt(formula.getAddPercentsMin()[i], formula.getAddPercentsMax()[i]);
                                    }

                                    EquipmentChest newEquip = new EquipmentChest();
                                    newEquip.setEquipment(formula.getResultEquip());
                                    newEquip.setVipLevel((byte) (formula.getLevel() + 1));
                                    newEquip.setAddPoints(addPoints);
                                    newEquip.setAddPercents(addPercents);

                                    // Thực hiện trừ xu / nguyên liệu và thêm trang bị mới
                                    if (!hasMaterial) {
                                        user.updateXu(-materialPriceXu);
                                    }
                                    user.updateInventory(null, requiredEquip, null, itemsToRemove);
                                    user.addEquipment(newEquip);
                                    crafted = true;
                                }
                            }
                        }
                    }
                }
            }
        }

        if (invalidFormula) {
            return;
        }
        sendFormulaProcessingResult(session, crafted ? GameString.ITEM_CRAFT_SUCCESS : GameString.ITEM_CRAFT_FAILURE);
    }

    private static boolean hasValidStatRanges(Formula formula) {
        byte[] pointsMin = formula.getAddPointsMin();
        byte[] pointsMax = formula.getAddPointsMax();
        byte[] percentsMin = formula.getAddPercentsMin();
        byte[] percentsMax = formula.getAddPercentsMax();
        if (pointsMin == null || pointsMax == null || percentsMin == null || percentsMax == null) {
            return false;
        }
        if (pointsMin.length < 5 || pointsMax.length < 5 || percentsMin.length < 5 || percentsMax.length < 5) {
            return false;
        }
        for (int i = 0; i < 5; i++) {
            if (pointsMin[i] > pointsMax[i] || percentsMin[i] > percentsMax[i]) {
                return false;
            }
        }
        return true;
    }

    private void sendFormulaProcessingResult(Session session, String message) throws IOException {
        Message ms = new Message(Cmd.FOMULA);
        DataOutputStream ds = ms.writer();
        ds.writeByte(0);
        ds.writeUTF(message);
        ds.flush();
        sendMessage(session, ms);
    }
}
