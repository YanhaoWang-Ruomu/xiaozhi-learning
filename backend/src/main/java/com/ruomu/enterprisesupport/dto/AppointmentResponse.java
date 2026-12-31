package com.ruomu.enterprisesupport.dto;

import java.time.LocalDate;

public record AppointmentResponse(
        String appointmentId, String status, String customerId, String service,
        LocalDate appointmentDate, String timeZone, String message, String cancelledAt,
        AppointmentSessionSelection session
) {
    public AppointmentResponse(String appointmentId, String status, String customerId,
                               String service, LocalDate appointmentDate, String timeZone, String message,
                               String cancelledAt) {
        this(appointmentId, status, customerId, service, appointmentDate, timeZone,
                message, cancelledAt, null);
    }

    public AppointmentResponse(String appointmentId, String status, String customerId,
                               String service, LocalDate appointmentDate, String timeZone, String message) {
        this(appointmentId, status, customerId, service, appointmentDate, timeZone,
                message, null, null);
    }
}