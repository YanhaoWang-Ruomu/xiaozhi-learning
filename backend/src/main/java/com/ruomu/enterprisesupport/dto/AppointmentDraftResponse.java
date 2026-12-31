package com.ruomu.enterprisesupport.dto;

import java.time.LocalDate;

public record AppointmentDraftResponse(
        String draftId, String status, String customerId, String service,
        LocalDate appointmentDate, String timeZone, String appointmentId, String message,
        AppointmentSessionSelection session
) {
    public AppointmentDraftResponse(String draftId, String status, String customerId,
                                    String service, LocalDate appointmentDate, String timeZone,
                                    String appointmentId, String message) {
        this(draftId, status, customerId, service, appointmentDate, timeZone,
                appointmentId, message, null);
    }
}