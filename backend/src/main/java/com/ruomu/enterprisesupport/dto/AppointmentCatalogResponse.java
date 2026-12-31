package com.ruomu.enterprisesupport.dto;

import java.util.List;

public record AppointmentCatalogResponse(
        String status,
        String customerId,
        String service,
        String timeZone,
        List<SpecialistItem> specialists,
        List<TimeSlotItem> timeSlots,
        String message
) {

    public record SpecialistItem(
            String specialistId,
            String specialistName
    ) {
    }

    public record TimeSlotItem(
            String slotId,
            String slotName,
            String startTime,
            String endTime
    ) {
    }
}