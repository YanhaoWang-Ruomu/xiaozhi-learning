package com.ruomu.enterprisesupport.service;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.ruomu.enterprisesupport.service.SupportTicketService.Draft;
import com.ruomu.enterprisesupport.service.SupportTicketService.Event;
import com.ruomu.enterprisesupport.service.SupportTicketService.Ticket;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "enterprise.auth.integration", matches = "true")
class SupportTicketIntegrationTest {
    private MongoClient client;
    private MongoTemplate mongo;
    private SupportTicketService service;

    @BeforeEach
    void setup() {
        client = MongoClients.create("mongodb://127.0.0.1:27017/?serverSelectionTimeoutMS=5000");
        mongo = new MongoTemplate(client, "ticket_test_" + UUID.randomUUID().toString().replace("-", ""));
        service = new SupportTicketService(mongo);
    }

    @AfterEach
    void cleanup() {
        try {
            if (mongo != null) mongo.getDb().drop();
        } finally {
            if (client != null) client.close();
        }
    }

    private static Draft example(String key, String title) {
        return new Draft(key, "OCI", "ACCESS", "MEDIUM", title, "演示环境登录超时");
    }

    private static void status(int code, Runnable operation) {
        assertEquals(code, assertThrows(ResponseStatusException.class, operation::run).getStatusCode().value());
    }

    @Test
    void everyReadAndWriteScopesToTheAccount() {
        var draft = example("request-123", "连接错误");
        var ticket = service.create(draft, "a");
        String id = ticket.ticketId();
        assertEquals("LOCAL_COURSE_DEMO", ticket.scope());
        assertEquals("DRAFT", ticket.status());
        assertTrue(service.list("b", null, 30, null, null).isEmpty());
        status(404, () -> service.get(id, "b"));
        status(404, () -> service.submit(id, "b", true));
        status(404, () -> service.close(id, "b", true));
        status(404, () -> service.followup(id, "b", "note-0001", "补充", true));
        status(404, () -> service.list("b", id, 30, null, null));
        status(400, () -> service.submit(id, "a", false));
        status(400, () -> service.close(id, "a", false));
        status(409, () -> service.followup(id, "a", "note-0001", "草稿补充", true));
        assertNotEquals(id, service.create(draft, "b").ticketId());
        assertEquals(ticket, new SupportTicketService(mongo).get(id, "a"));
        var closed = service.close(id, "a", true);
        assertEquals("CLOSED", closed.status());
        assertEquals(closed, service.create(draft, "a"));
        status(409, () -> service.submit(id, "a", true));
    }

    private static Ticket parallel(Callable<Ticket> operation) throws Exception {
        var executor = Executors.newFixedThreadPool(4);
        try {
            var results = new ArrayList<Future<Ticket>>();
            for (int i = 0; i < 8; i++) results.add(executor.submit(operation));
            var winner = results.get(0).get(10, TimeUnit.SECONDS);
            for (var result : results) assertEquals(winner, result.get(10, TimeUnit.SECONDS));
            return winner;
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void retriesAndCompetingRequestsCannotDuplicateTicketsOrEvents() throws Exception {
        var draft = example("request-123", "测试环境访问");
        var ticket = parallel(() -> service.create(draft, "a"));
        String id = ticket.ticketId();
        assertEquals(1, mongo.getCollection("support_tickets").countDocuments());
        status(409, () -> service.create(example("request-123", "标题变化"), "a"));
        assertEquals("SUBMITTED", parallel(() -> service.submit(id, "a", true)).status());
        status(400, () -> service.followup(id, "a", "note-0001", "补充", false));
        status(400, () -> service.followup(id, "a", "note-0001", "密码=hidden", true));
        status(400, () -> service.followup(id, "a", "note-0001", "x".repeat(1001), true));
        status(409, () -> service.followup(id, "a", "request-123", "补充", true));
        var note = parallel(() -> service.followup(id, "a", "note-0001", "复现步骤", true));
        assertEquals("复现步骤", note.timeline().get(2).message());
        status(409, () -> service.followup(id, "a", "note-0001", "不一致", true));
        var closed = parallel(() -> service.close(id, "a", true));
        assertEquals(List.of("CREATED", "SUBMITTED", "FOLLOWUP", "CLOSED"),
                closed.timeline().stream().map(Event::type).toList());
        assertEquals(closed, service.followup(id, "a", "note-0001", "复现步骤", true));
        status(409, () -> service.followup(id, "a", "note-0002", "新内容", true));
        status(409, () -> service.submit(id, "a", true));
    }

    @Test
    void pagingUsesCreationOrderEvenAfterAnUpdateAndSearchIsLiteral() {
        var first = service.create(example("request-001", "[A].*"), "a");
        var second = service.create(example("request-002", "B"), "a");
        service.submit(first.ticketId(), "a", true);
        var updated = service.followup(first.ticketId(), "a", "note-0001", "DEMO402", true);
        assertEquals(List.of(second), service.list("a", null, 1, null, null));
        assertEquals(List.of(updated), service.list("a", second.ticketId(), 1, null, null));
        assertEquals(List.of(updated), service.list("a", null, 30, null, ".*"));
        assertEquals(List.of(updated), service.list("a", null, 30, "SUBMITTED", "demo402"));
        assertTrue(service.list("a", null, 30, "DRAFT", "demo402").isEmpty());
        status(400, () -> service.list("a", null, 0, null, null));
        status(400, () -> service.list("a", null, 101, null, null));
        status(400, () -> service.list("a", null, 30, "UNKNOWN", null));
        status(400, () -> service.list("a", null, 30, null, "x".repeat(101)));
    }
}
