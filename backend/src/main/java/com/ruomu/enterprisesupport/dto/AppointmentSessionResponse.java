package com.ruomu.enterprisesupport.dto;

import java.time.LocalDate;
import java.util.List;

public record AppointmentSessionResponse(
        String status,
        String customerId,
        String service,
        LocalDate businessDate,
        String timeZone,
        boolean bookingEnabled,
        List<SessionItem> sessions,
        String message
) {
    public record SessionItem(
            String sessionId,
            LocalDate appointmentDate,
            String specialistId,
            String specialistName,
            String slotId,
            String slotName,
            String startTime,
            String endTime,
            int totalCapacity,
            String releaseAt,
            String releaseStatus,
            long activeAppointmentCount,
            long sessionRemaining,
            long dailyRemaining,
            long referenceRemaining,
            String bookingStatus,
            boolean bookable
    ) {}
}