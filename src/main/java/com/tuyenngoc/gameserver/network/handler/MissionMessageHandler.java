package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.entity.DailyMission;
import com.tuyenngoc.gameserver.entity.DailyMissionState;
import com.tuyenngoc.gameserver.entity.Mission;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.DailyMissionManager;
import com.tuyenngoc.gameserver.server.MissionManager;

import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public class MissionMessageHandler extends BaseMessageHandler {
    public MissionMessageHandler() {
        super();
    }

    MissionMessageHandler(MessageSender messageSender) {
        super(messageSender);
    }

    protected LocalDate today() {
        return LocalDate.now();
    }

    public void handleGetMissions(Session session, Message ms) throws IOException {
        if (us(session) == null || us(session).isNotWaiting()) {
            return;
        }
        byte action = ms.reader().readByte();
        if (action == 0) {
            sendMissionInfo(session);
        } else if (action == 1) {
            byte missionId = ms.reader().readByte();
            missionComplete(session, missionId);
        }
    }

    private void missionComplete(Session session, byte missionId) throws IOException {
        String message;
        if (missionId < 0) {
            DailyMission dailyMission = DailyMissionManager.getMissionByProtocolId(missionId);
            User.MissionClaimResult claimResult = us(session).claimDailyMission(missionId, today());
            switch (claimResult) {
                case NOT_FOUND -> message = GameString.MISSION_NOT_FOUND;
                case NOT_COMPLETED -> message = GameString.MISSION_NOT_COMPLETED;
                case ALREADY_COMPLETED -> message = GameString.MISSION_COMPLETED;
                case SUCCESS -> {
                    sendMissionInfo(session);
                    message = GameString.createMissionCompleteMessage(
                            dailyMission != null ? dailyMission.getReward() : "");
                }
                default -> message = GameString.MISSION_NOT_FOUND;
            }
        } else {
            Mission mission = MissionManager.getMissionById(missionId);
            User.MissionClaimResult claimResult = us(session).claimMission(mission);
            switch (claimResult) {
                case NOT_FOUND -> message = GameString.MISSION_NOT_FOUND;
                case NOT_COMPLETED -> message = GameString.MISSION_NOT_COMPLETED;
                case ALREADY_COMPLETED -> message = GameString.MISSION_COMPLETED;
                case SUCCESS -> {
                    sendMissionInfo(session);
                    message = GameString.createMissionCompleteMessage(mission.getReward());
                }
                default -> message = GameString.MISSION_NOT_FOUND;
            }
        }
        messageSender.sendMoneyErrorMessage(us(session), message);
    }

    private void sendMissionInfo(Session session) throws IOException {
        User user = us(session);
        LocalDate currentDate = today();
        Message ms = new Message(Cmd.MISSISON);
        DataOutputStream ds = ms.writer();
        synchronized (user) {
            // 1. Nhiệm vụ hằng ngày hiển thị trên đầu danh sách (ID âm -1..-127, ẩn sau khi nhận)
            DailyMissionState dailyState = user.ensureDailyMissionsCurrent(currentDate);
            if (dailyState != null && dailyState.getEntries() != null) {
                for (DailyMissionState.Entry entry : dailyState.getEntries()) {
                    if (entry.isClaimed()) {
                        continue;
                    }
                    DailyMission dailyMission = DailyMissionManager.getMissionById(entry.getMissionId());
                    if (dailyMission == null || dailyMission.getRequirement() <= 0) {
                        continue;
                    }
                    int progress = Math.max(0, entry.getProgress());
                    ds.writeByte(dailyMission.getProtocolId());
                    ds.writeByte(1);
                    ds.writeUTF(dailyMission.getName());
                    ds.writeUTF(dailyMission.getReward());
                    ds.writeInt(dailyMission.getRequirement());
                    ds.writeInt(Math.min(progress, dailyMission.getRequirement()));
                    ds.writeBoolean(progress >= dailyMission.getRequirement());
                }
            }

            // 2. Nhiệm vụ thành tựu dài hạn (ID dương 1..127)
            int[] progressArr = user.getMission();
            byte[] levelArr = user.getMissionLevel();
            if (progressArr != null && levelArr != null) {
                for (Map.Entry<Byte, List<Byte>> entry : MissionManager.MISSIONS_BY_TYPE.entrySet()) {
                    byte missionType = entry.getKey();
                    if (missionType < 0 || missionType >= progressArr.length || missionType >= levelArr.length) {
                        continue;
                    }
                    byte currentLevel = levelArr[missionType] < 1 ? 1 : levelArr[missionType];
                    Mission mission = MissionManager.getMissionByTypeAndLevel(missionType, currentLevel);
                    if (mission == null) {
                        continue;
                    }
                    int progress = Math.max(0, progressArr[missionType]);
                    ds.writeByte(mission.getId());
                    ds.writeByte(mission.getLevel());
                    ds.writeUTF(mission.getName());
                    ds.writeUTF(mission.getReward());
                    ds.writeInt(mission.getRequirement());
                    ds.writeInt(Math.min(progress, mission.getRequirement()));
                    ds.writeBoolean(progress >= mission.getRequirement());
                }
            }
        }
        ds.flush();
        sendMessage(session, ms);
    }
}
