package com.ruomu.enterprisesupport.dto;

import java.time.LocalDate;

public record CreateAppointmentRequest(
        String customerId, String service, LocalDate appointmentDate, String sessionId
) {
    // 兼容已有工具、网页以及历史草稿的按日期预约。
    public CreateAppointmentRequest(String customerId, String service, LocalDate appointmentDate) {
        this(customerId, service, appointmentDate, null);
    }
}