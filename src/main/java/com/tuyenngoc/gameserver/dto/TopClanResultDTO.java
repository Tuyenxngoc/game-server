package com.tuyenngoc.gameserver.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.List;

@Getter
@AllArgsConstructor
public class TopClanResultDTO {
    private final byte page;
    private final List<ClanDTO> clans;
}