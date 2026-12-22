package com.tuyenngoc.gameserver.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserMailDTO {
    private long userMailId;
    private int userId;
    private String title;
    private String content;
    private String rewardType;
    private String rewardValue;
    private String source;
    private Long sourceId;
}
