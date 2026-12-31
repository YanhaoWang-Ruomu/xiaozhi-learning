package com.ruomu.enterprisesupport.controller;

import com.ruomu.enterprisesupport.dto.AppointmentSessionResponse;
import com.ruomu.enterprisesupport.service.AppointmentSessionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AppointmentSessionController {
    private final AppointmentSessionService sessionService;

    public AppointmentSessionController(AppointmentSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @GetMapping("/api/appointment/sessions")
    public AppointmentSessionResponse getSessions(
            @RequestParam(name = "customerId") String customerId,
            @RequestParam(name = "service") String service) {
        return sessionService.findSessions(customerId, service);
    }
}
