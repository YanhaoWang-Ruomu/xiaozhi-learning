package com.ruomu.enterprisesupport.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.ruomu.enterprisesupport.security.AccountUser;
import com.ruomu.enterprisesupport.service.SupportTicketService;
import com.ruomu.enterprisesupport.service.SupportTicketService.Draft;
import com.ruomu.enterprisesupport.service.SupportTicketService.Ticket;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/support-tickets")
public class SupportTicketController {
    public record Action(JsonNode confirmed) {}
    public record Followup(String requestId, String message, JsonNode confirmed) {}

    private final SupportTicketService tickets;

    public SupportTicketController(SupportTicketService tickets) {
        this.tickets = tickets;
    }

    @GetMapping
    public List<Ticket> list(@RequestParam(name = "before", required = false) String before,
                             @RequestParam(name = "limit", defaultValue = "30") int limit,
                             @RequestParam(name = "status", required = false) String status,
                             @RequestParam(name = "q", required = false) String query,
                             Authentication auth) {
        return tickets.list(AccountUser.require(auth).userId(), before, limit, status, query);
    }

    @GetMapping("/{id}")
    public Ticket get(@PathVariable("id") String id, Authentication auth) {
        return tickets.get(id, AccountUser.require(auth).userId());
    }

    @PostMapping
    public Ticket create(@RequestBody Draft draft, Authentication auth) {
        return tickets.create(draft, AccountUser.require(auth).userId());
    }

    @PostMapping("/{id}/submit")
    public Ticket submit(@PathVariable("id") String id, @RequestBody Action action, Authentication auth) {
        return tickets.submit(id, AccountUser.require(auth).userId(), confirmed(action.confirmed()));
    }

    @PostMapping("/{id}/close")
    public Ticket close(@PathVariable("id") String id, @RequestBody Action action, Authentication auth) {
        return tickets.close(id, AccountUser.require(auth).userId(), confirmed(action.confirmed()));
    }

    @PostMapping("/{id}/followups")
    public Ticket followup(@PathVariable("id") String id, @RequestBody Followup note, Authentication auth) {
        return tickets.followup(id, AccountUser.require(auth).userId(),
                note.requestId(), note.message(), confirmed(note.confirmed()));
    }

    // No string/numeric coercion of a user's affirmative action.
    private static boolean confirmed(JsonNode flag) {
        return flag != null && flag.isBoolean() && flag.booleanValue();
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> error(ResponseStatusException error) {
        String message = error.getReason() == null ? "工单操作未完成" : error.getReason();
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", message));
    }
}
