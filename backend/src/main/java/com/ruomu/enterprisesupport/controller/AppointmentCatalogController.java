package com.ruomu.enterprisesupport.controller;

import com.ruomu.enterprisesupport.dto.AppointmentCatalogResponse;
import com.ruomu.enterprisesupport.service.AppointmentCatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AppointmentCatalogController {

    private final AppointmentCatalogService catalogService;

    public AppointmentCatalogController(
            AppointmentCatalogService catalogService) {

        this.catalogService = catalogService;
    }

    @GetMapping("/api/appointment/catalog")
    public AppointmentCatalogResponse getCatalog(
            @RequestParam(name = "customerId") String customerId,
            @RequestParam(name = "service") String service) {

        return catalogService.findCatalog(
                customerId,
                service
        );
    }
}