package com.ruomu.enterprisesupport.dto;

import java.time.LocalDate;
import java.util.List;

public record AppointmentScheduleResponse(
        String status,
        String customerId,
        String service,
        LocalDate businessDate,
        String timeZone,
        boolean capacityEnforced,
        List<ScheduleItem> schedules,
        String message
) {

    public record ScheduleItem(
            LocalDate appointmentDate,
            int totalCapacity,
            long activeAppointmentCount,
            long referenceRemaining,
            String releaseAt,
            String bookingStatus,
            boolean bookable
    ) {
    }
}