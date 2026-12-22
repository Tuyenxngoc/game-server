package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.Equipment;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Reward {
    private byte type;
    private byte itemIndex;
    private short quantity;
    private short xu;
    private short xp;
    private EquipmentChest equip;
    private SpecialItemChest specialItem;

    public void coins(short xu) {
        this.type = 0;
        this.xu = xu;
    }

    public void items(byte itemIndex, byte quantity) {
        this.type = 1;
        this.itemIndex = itemIndex;
        this.quantity = quantity;
    }

    public boolean equip() {
        Equipment equipment = EquipmentManager.getRandomEquipment(
                eq ->
                        eq.isOnSale()
                                && !eq.isDisguise()
                                && eq.getPriceXu() > 0
                                && eq.getPriceXu() < 200_000
        );
        if (equipment == null) {
            return false;
        }
        this.type = 2;
        equip = new EquipmentChest();
        equip.setEquipment(equipment);
        return true;
    }

    public void xp(short xp) {
        this.type = 3;
        this.xp = xp;
    }

    public boolean specialItems(byte id, byte quantity) {
        var specialItemDef = SpecialItemManager.getSpecialItemById(id);
        if (specialItemDef == null) {
            return false;
        }
        this.type = 4;
        specialItem = new SpecialItemChest();
        specialItem.setItem(specialItemDef);
        specialItem.setQuantity(quantity);
        return true;
    }
}
