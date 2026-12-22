package com.tuyenngoc.gameserver.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Character {
    private byte id;
    private String name;
    private int priceXu;
    private int priceLuong;
    private byte windResistance;
    private byte minAngle;
    private short damage;
    private byte bulletDamage;
    private byte bulletCount;
}