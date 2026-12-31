package com.ruomu.enterprisesupport.controller;

import com.ruomu.enterprisesupport.dto.AppointmentRuleResponse;
import com.ruomu.enterprisesupport.dto.AppointmentScheduleResponse;
import com.ruomu.enterprisesupport.service.AppointmentRuleService;
import com.ruomu.enterprisesupport.service.AppointmentScheduleService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class AppointmentRuleController {

    private final AppointmentRuleService ruleService;
    private final AppointmentScheduleService scheduleService;

    public AppointmentRuleController(
            AppointmentRuleService ruleService,
            AppointmentScheduleService scheduleService) {

        this.ruleService = ruleService;
        this.scheduleService = scheduleService;
    }

    @GetMapping("/api/appointment/rules")
    public AppointmentRuleResponse getRules(
            @RequestParam(name = "customerId") String customerId) {

        if (customerId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "customerId 不能为空"
            );
        }

        return ruleService.findRule(customerId);
    }

    @GetMapping("/api/appointment/schedules")
    public AppointmentScheduleResponse getSchedules(
            @RequestParam(name = "customerId") String customerId,
            @RequestParam(name = "service") String service) {

        AppointmentScheduleResponse response =
                scheduleService.findSchedules(customerId, service);

        if ("INVALID_INPUT".equals(response.status())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    response.message()
            );
        }

        return response;
    }
}