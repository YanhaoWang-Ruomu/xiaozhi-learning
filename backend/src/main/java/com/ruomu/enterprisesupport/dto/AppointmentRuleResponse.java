package com.ruomu.enterprisesupport.dto;

public record AppointmentRuleResponse(
        String status,
        String customerId,
        String customerName,
        Integer advanceDays,
        String releaseTime,
        String timeZone,
        String source,
        String message
) {
}