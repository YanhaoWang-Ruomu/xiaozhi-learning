package com.ruomu.enterprisesupport.service;

import com.mongodb.MongoWriteException;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.client.model.ReturnDocument;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Sorts.descending;
import static com.mongodb.client.model.Updates.*;

/** Account-owned, local support requests. No connection to an external support system. */
@Service
public class SupportTicketService {
    public record Draft(String requestId, String product, String category, String impact, String title,
                        String description) {}
    public record Event(String type, String at, String message, String requestId) {}
    public record Ticket(String ticketId, String requestId, String status, String product, String category,
                         String impact, String title, String description, String createdAt, String updatedAt,
                         String scope, List<Event> timeline) {}

    private static final Set<String> PRODUCTS = Set.of("OCI", "DATABASE", "MYSQL", "FUSION");
    private static final Set<String> CATEGORIES = Set.of("ACCESS", "CONFIGURATION", "BILLING", "INCIDENT");
    private static final Set<String> IMPACTS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> STATES = Set.of("DRAFT", "SUBMITTED", "CLOSED");
    private static final int MAX_FOLLOWUPS = 100;
    // Fixed-width UTC values keep Mongo sort order consistent with the cursor.
    private static final DateTimeFormatter UTC = new DateTimeFormatterBuilder().appendInstant(9).toFormatter();
    private final MongoCollection<Document> rows;

    public SupportTicketService(MongoTemplate mongo) {
        rows = mongo.getCollection("support_tickets");
        rows.createIndex(Indexes.ascending("userId", "requestId"), new IndexOptions().unique(true));
        rows.createIndex(Indexes.compoundIndex(Indexes.ascending("userId"), Indexes.descending("createdAt", "_id")));
    }

    static Draft validate(Draft draft) {
        if (draft == null) throw bad("请填写工单内容");
        String requestId = requestId(draft.requestId());
        String product = text(draft.product(), 32);
        String category = text(draft.category(), 32);
        String impact = text(draft.impact(), 16);
        if (!PRODUCTS.contains(product)) throw bad("请选择支持的产品线");
        if (!CATEGORIES.contains(category)) throw bad("请选择问题类别");
        if (!IMPACTS.contains(impact)) throw bad("请选择影响程度");
        String title = text(draft.title(), 120);
        String description = text(draft.description(), 1500);
        checkCredentials(title + "\n" + description);
        return new Draft(requestId, product, category, impact, title, description);
    }

    private static String text(String input, int max) {
        if (input == null || input.isBlank() || input.length() > max || input.indexOf('\0') >= 0)
            throw bad("工单字段缺失、过长或含无效字符");
        return input.strip();
    }

    private static String requestId(String input) {
        if (input == null || !input.matches("[a-zA-Z0-9-]{8,64}")) throw bad("工单请求编号无效");
        return input;
    }

    private static void checkCredentials(String content) {
        if (EnterpriseRequestBoundary.containsCredentials(content)) throw bad("请移除凭据、私钥和连接串，再保存去敏后的描述");
    }

    public Ticket create(Draft input, String user) {
        var d = validate(input);
        String now = UTC.format(Instant.now());
        var row = new Document("_id", "DEMO-SR-" + UUID.randomUUID()).append("userId", user)
                .append("requestId", d.requestId()).append("status", "DRAFT")
                .append("product", d.product()).append("category", d.category()).append("impact", d.impact())
                .append("title", d.title()).append("description", d.description())
                .append("createdAt", now).append("updatedAt", now).append("followupCount", 0)
                .append("timeline", List.of(event("CREATED", now, "", d.requestId())));
        try {
            rows.insertOne(row);
            return view(row);
        } catch (MongoWriteException error) {
            if (error.getError().getCode() != 11000) throw error;
            // Reusing an idempotency key never silently overwrites the original request.
            Document existing = rows.find(and(eq("userId", user), eq("requestId", d.requestId()))).first();
            if (existing == null) throw error;
            Ticket ticket = view(existing);
            if (!d.equals(new Draft(ticket.requestId(), ticket.product(), ticket.category(), ticket.impact(),
                    ticket.title(), ticket.description()))) throw conflict("同一请求编号的内容已变更，请先核实原工单");
            return ticket;
        }
    }

    public List<Ticket> list(String user, String before, int limit, String status, String q) {
        if (limit < 1 || limit > 100) throw bad("每页数量须为1到100");
        var conditions = new ArrayList<Bson>();
        conditions.add(eq("userId", user));
        if (status != null && !status.isBlank()) {
            if (!STATES.contains(status)) throw bad("不支持的工单状态");
            conditions.add(eq("status", status));
        }
        if (q != null && !q.isBlank()) {
            String literal = Pattern.quote(text(q, 100));
            conditions.add(or(regex("_id", literal, "i"), regex("title", literal, "i"),
                    regex("description", literal, "i"), regex("product", literal, "i"),
                    regex("timeline.message", literal, "i")));
        }
        if (before != null && !before.isBlank()) {
            Ticket cursor = get(before, user);
            conditions.add(or(lt("createdAt", cursor.createdAt()),
                    and(eq("createdAt", cursor.createdAt()), lt("_id", cursor.ticketId()))));
        }
        return rows.find(and(conditions)).sort(descending("createdAt", "_id")).limit(limit)
                .map(SupportTicketService::view).into(new ArrayList<>());
    }

    private static Bson owner(String id, String user) {
        return and(eq("_id", id), eq("userId", user));
    }

    public Ticket get(String id, String user) {
        Document row = rows.find(owner(id, user)).first();
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "工单不存在或不属于当前账号");
        return view(row);
    }

    public Ticket submit(String id, String user, boolean confirmed) {
        if (!confirmed) throw bad("请单独确认提交本地工单");
        return transition(id, user, "SUBMITTED", eq("status", "DRAFT"));
    }

    public Ticket close(String id, String user, boolean confirmed) {
        if (!confirmed) throw bad("请单独确认关闭本地工单");
        return transition(id, user, "CLOSED", in("status", "DRAFT", "SUBMITTED"));
    }

    // State and history change together. Retries return the existing state without appending another event.
    private Ticket transition(String id, String user, String target, Bson allowed) {
        String now = UTC.format(Instant.now());
        Document row = rows.findOneAndUpdate(and(owner(id, user), allowed),
                combine(set("status", target), set("updatedAt", now), push("timeline", event(target, now, "", ""))),
                new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
        if (row != null) return view(row);
        Ticket existing = get(id, user);
        if (target.equals(existing.status())) return existing;
        throw conflict("工单状态已变化，请同步后核实");
    }

    public Ticket followup(String id, String user, String request, String input, boolean confirmed) {
        if (!confirmed) throw bad("请确认追加说明");
        String key = requestId(request);
        String message = text(input, 1000);
        checkCredentials(message);
        String now = UTC.format(Instant.now());
        Document row = rows.findOneAndUpdate(
                and(owner(id, user), eq("status", "SUBMITTED"), ne("requestId", key),
                        ne("timeline.requestId", key), or(exists("followupCount", false), lt("followupCount", MAX_FOLLOWUPS))),
                combine(inc("followupCount", 1), set("updatedAt", now),
                        push("timeline", event("FOLLOWUP", now, message, key))),
                new FindOneAndUpdateOptions().returnDocument(ReturnDocument.AFTER));
        if (row != null) return view(row);
        Ticket existing = get(id, user);
        for (Event e : existing.timeline()) {
            if (!key.equals(e.requestId())) continue;
            if ("FOLLOWUP".equals(e.type()) && message.equals(e.message())) return existing;
            throw conflict("请求编号已使用，请核实已有内容");
        }
        if (!"SUBMITTED".equals(existing.status())) throw conflict("只能给已提交且未关闭的工单追加说明");
        throw conflict("追加说明已达上限，请新建工单");
    }

    private static Document event(String type, String at, String message, String requestId) {
        return new Document("type", type).append("at", at).append("message", message).append("requestId", requestId);
    }

    private static Ticket view(Document row) {
        var events = row.getList("timeline", Document.class, List.of()).stream()
                .map(e -> new Event(e.getString("type"), e.getString("at"), e.getString("message"), e.getString("requestId")))
                .toList();
        return new Ticket(row.getString("_id"), row.getString("requestId"), row.getString("status"),
                row.getString("product"), row.getString("category"), row.getString("impact"), row.getString("title"),
                row.getString("description"), row.getString("createdAt"), row.getString("updatedAt"),
                "LOCAL_COURSE_DEMO", events);
    }

    private static ResponseStatusException bad(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
