package com.tuyenngoc.gameserver.network;

import com.tuyenngoc.gameserver.constant.UserAction;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.FabricateItem;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-session pending inventory transaction state (gem imbue/upgrade/sell, equipment sell/remove gem).
 * Accessed exclusively from the owning Session's single virtual thread.
 */
@Getter
@Setter
public class InventoryTransactionState {
    private UserAction userAction;
    private int totalTransactionAmount;
    private FabricateItem fabricateItem;
    private int fabricateBatchCount = 1;
    private final List<EquipmentChest> selectedEquips = new ArrayList<>();
    private final List<SpecialItemChest> selectedSpecialItems = new ArrayList<>();
}
