package com.tuyenngoc.gameserver.dto;

import com.tuyenngoc.gameserver.constant.AccountStatus;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AccountDTO {
    private String accountId;
    private AccountStatus status;
}
