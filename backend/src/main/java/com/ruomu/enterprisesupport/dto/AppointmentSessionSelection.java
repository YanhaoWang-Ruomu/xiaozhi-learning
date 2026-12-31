package com.ruomu.enterprisesupport.dto;

// 保存用户核对过的技术顾问、时段快照，避免目录改名后历史预约跟着变化。
public record AppointmentSessionSelection(
        String sessionId, String specialistId, String specialistName,
        String slotId, String slotName, String startTime, String endTime
) {}