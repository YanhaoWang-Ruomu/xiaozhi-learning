package com.ruomu.enterprisesupport.service;

import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.FindOneAndUpdateOptions;
import com.mongodb.client.model.ReturnDocument;
import com.ruomu.enterprisesupport.dto.AppointmentDraftResponse;
import com.ruomu.enterprisesupport.dto.AppointmentResponse;
import com.ruomu.enterprisesupport.dto.AppointmentSessionSelection;
import com.ruomu.enterprisesupport.dto.CreateAppointmentRequest;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.mongodb.client.model.Filters.and;
import static com.mongodb.client.model.Filters.eq;
import static com.mongodb.client.model.Sorts.descending;
import static com.mongodb.client.model.Updates.combine;
import static com.mongodb.client.model.Updates.set;

@Service
public class AppointmentDraftService {

    private static final String TIME_ZONE =
            AppointmentBookingPolicy.ZONE.getId();

    private final MongoCollection<Document> collection;
    private final AppointmentService appointmentService;

    public AppointmentDraftService(
            MongoTemplate mongoTemplate,
            AppointmentService appointmentService) {

        this.collection = mongoTemplate.getCollection(
                "demo_appointment_drafts"
        );
        this.appointmentService = appointmentService;
    }

    public AppointmentDraftResponse createDraft(
            CreateAppointmentRequest request) {

        return insertDraft(request, null, null);
    }

    public AppointmentDraftResponse createDraft(
            CreateAppointmentRequest request,
            String conversationId) {

        String normalizedId = requireConversationId(conversationId);
        return insertDraft(request, normalizedId, null);
    }

    AppointmentDraftResponse createWorkflowDraft(CreateAppointmentRequest request, String conversationId, String stableId) {
        if (stableId == null || !stableId.matches("DRAFT-FLOW-[0-9a-f-]{36}")) throw new IllegalArgumentException("Invalid workflow id");
        return insertDraft(request, requireConversationId(conversationId), stableId);
    }
    private AppointmentDraftResponse insertDraft(
            CreateAppointmentRequest request,
            String conversationId, String stableId) {
        if (stableId != null) {
            Document existing = collection.find(eq("_id", stableId)).first();
            if (existing != null) {
                if (!java.util.Objects.equals(conversationId, existing.getString("conversationId")) ||
                    !java.util.Objects.equals(request.sessionId(), existing.getString("sessionId")) ||
                    !java.util.Objects.equals(request.appointmentDate().toString(), existing.getString("appointmentDate")) ||
                    !java.util.Objects.equals(request.customerId(), existing.getString("customerId")) ||
                    !java.util.Objects.equals(request.service(), existing.getString("service")))
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "恢复参数与原草稿不一致");
                return toResponse(existing);
            }
        }

        // 草稿只检查企业客户、服务类型和日期范围，
        // 不要求已经开放确认。
        AppointmentBookingPolicy.validateSelection(
                request,
                Instant.now()
        );

        var session = appointmentService.sessionForDraft(request);
        String customerId = normalize(request.customerId());
        String service = normalize(request.service());
        LocalDate appointmentDate = request.appointmentDate();
        String draftId = stableId == null ? "DRAFT-" + UUID.randomUUID() : stableId;

        Document document = new Document("_id", draftId)
                .append("status", "PENDING_CONFIRMATION")
                .append("customerId", customerId)
                .append("service", service)
                .append("appointmentDate", appointmentDate.toString())
                .append("timeZone", TIME_ZONE)
                .append("createdAt", Instant.now().toString());

        if (conversationId != null) {
            document.append("conversationId", conversationId);
        }

        if (session != null) {
            document.append("sessionId", session.sessionId())
                    .append("specialistId", session.specialistId())
                    .append("specialistName", session.specialistName())
                    .append("slotId", session.slotId())
                    .append("slotName", session.slotName())
                    .append("startTime", session.startTime())
                    .append("endTime", session.endTime());
        }
        try { collection.insertOne(document); }
        catch (com.mongodb.MongoWriteException e) {
            if (stableId == null || e.getError().getCode() != 11000) throw e;
            return insertDraft(request, conversationId, stableId);
        }
        return toResponse(document);
    }

    public AppointmentDraftResponse findById(String draftId) {
        return toResponse(requireDraft(draftId));
    }

    public List<AppointmentDraftResponse> findByConversationId(
            String conversationId) {

        String normalizedId = requireConversationId(conversationId);
        List<AppointmentDraftResponse> responses = new ArrayList<>();

        collection.find(eq("conversationId", normalizedId))
                .sort(descending("createdAt", "_id"))
                .limit(100)
                .forEach(document -> responses.add(toResponse(document)));

        return responses;
    }

    public AppointmentResponse confirm(String draftId) {
        Document draft = recoverLegacyAppointment(
                requireDraft(draftId)
        );

        String id = draft.getString("_id");

        if ("PENDING_CONFIRMATION".equals(draft.getString("status"))) {
            Instant acceptedAt = Instant.now();

            // 在修改草稿状态前校验。
            // 未开放确认时抛出409，草稿仍为待确认。
            appointmentService.validateForConfirmation(
                    toRequest(draft),
                    acceptedAt
            );

            Document claimed = collection.findOneAndUpdate(
                    and(
                            eq("_id", id),
                            eq("status", "PENDING_CONFIRMATION"),
                            eq("appointmentId", null)
                    ),
                    combine(
                            set("status", "CONFIRMING"),
                            set(
                                    "confirmationStartedAt",
                                    acceptedAt.toString()
                            )
                    ),
                    new FindOneAndUpdateOptions()
                            .returnDocument(ReturnDocument.AFTER)
            );

            draft = claimed == null
                    ? requireDraft(id)
                    : claimed;
        }

        String status = draft.getString("status");

        if ("CANCELLED".equals(status)) {
            throw conflict(
                    "草稿已取消，不能再确认，请重新创建草稿"
            );
        }

        if ("CONFIRMED".equals(status)) {
            return requireActiveAppointment(
                    draft.getString("appointmentId")
            );
        }

        if (!"CONFIRMING".equals(status)) {
            throw conflict(
                    "当前草稿状态不允许确认，请重新查询"
            );
        }

        String acceptedAtText = draft.getString(
                "confirmationStartedAt"
        );

        if (acceptedAtText == null) {
            throw conflict(
                    "草稿缺少首次确认时间，请检查后台记录"
            );
        }

        AppointmentResponse appointment;

        try {
            appointment = appointmentService.createForConfirmedDraft(
                    toRequest(draft),
                    id,
                    Instant.parse(acceptedAtText),
                    toSession(draft)
            );
        } catch (AppointmentRejectedException exception) {
            // 只关闭已经在MySQL持久化拒绝的草稿。
            // 网络异常、超时、未知提交结果仍保留CONFIRMING，
            // 以便安全重试。
            collection.updateOne(
                    and(
                            eq("_id", id),
                            eq("status", "CONFIRMING"),
                            eq("appointmentId", null)
                    ),
                    combine(
                            set("status", "CANCELLED"),
                            set("cancelledAt", Instant.now().toString()),
                            set("failureReason", exception.getReason())
                    )
            );

            throw exception;
        }

        var result = collection.updateOne(
                and(
                        eq("_id", id),
                        eq("status", "CONFIRMING"),
                        eq("appointmentId", null)
                ),
                combine(
                        set("status", "CONFIRMED"),
                        set(
                                "appointmentId",
                                appointment.appointmentId()
                        ),
                        set("confirmedAt", Instant.now().toString())
                )
        );

        if (result.getMatchedCount() == 0) {
            Document latest = requireDraft(id);

            if (!"CONFIRMED".equals(latest.getString("status"))
                    || !appointment.appointmentId().equals(
                    latest.getString("appointmentId")
            )) {

                throw conflict(
                        "预约结果与草稿状态不一致，请检查后台记录"
                );
            }
        }

        // 返回前重新查询，
        // 不能将已经取消的预约当作新创建成功。
        return requireActiveAppointment(
                appointment.appointmentId()
        );
    }

    private AppointmentResponse requireActiveAppointment(
            String appointmentId) {

        AppointmentResponse appointment =
                appointmentService.findById(appointmentId);

        if ("DEMO_CANCELLED".equals(appointment.status())) {
            throw conflict(
                    "该演示预约已取消，不能通过再次确认原草稿恢复；"
                            + "如需预约请新建草稿"
            );
        }

        if (!"DEMO_CREATED".equals(appointment.status())) {
            throw conflict("预约状态异常，请重新查询");
        }

        return appointment;
    }

    public AppointmentDraftResponse cancel(String draftId) {
        Document draft = recoverLegacyAppointment(
                requireDraft(draftId)
        );

        String id = draft.getString("_id");

        if ("PENDING_CONFIRMATION".equals(draft.getString("status"))) {
            Document cancelled = collection.findOneAndUpdate(
                    and(
                            eq("_id", id),
                            eq("status", "PENDING_CONFIRMATION"),
                            eq("appointmentId", null)
                    ),
                    combine(
                            set("status", "CANCELLED"),
                            set("cancelledAt", Instant.now().toString())
                    ),
                    new FindOneAndUpdateOptions()
                            .returnDocument(ReturnDocument.AFTER)
            );

            draft = cancelled == null
                    ? requireDraft(id)
                    : cancelled;
        }

        return switch (draft.getString("status")) {
            case "CANCELLED" -> toResponse(draft);

            case "CONFIRMED" -> throw conflict(
                    "草稿已确认，不能通过取消草稿来取消预约"
            );

            case "CONFIRMING" -> throw conflict(
                    "草稿已进入确认处理，不能取消；"
                            + "请重试原确认请求以完成处理"
            );

            default -> throw conflict(
                    "当前草稿状态不允许取消，请重新查询"
            );
        };
    }

    private CreateAppointmentRequest toRequest(Document draft) {
        return new CreateAppointmentRequest(
                draft.getString("customerId"),
                draft.getString("service"),
                LocalDate.parse(draft.getString("appointmentDate")),
                draft.getString("sessionId")
        );
    }

    private Document recoverLegacyAppointment(Document draft) {
        if (!"PENDING_CONFIRMATION".equals(draft.getString("status"))) {
            return draft;
        }

        String id = draft.getString("_id");

        AppointmentResponse existing =
                appointmentService.findExistingForDraft(
                        toRequest(draft),
                        id
                );

        if (existing == null) {
            return draft;
        }

        Document repaired = collection.findOneAndUpdate(
                and(
                        eq("_id", id),
                        eq("status", "PENDING_CONFIRMATION"),
                        eq("appointmentId", null)
                ),
                combine(
                        set("status", "CONFIRMED"),
                        set("appointmentId", existing.appointmentId()),
                        set("reconciledAt", Instant.now().toString())
                ),
                new FindOneAndUpdateOptions()
                        .returnDocument(ReturnDocument.AFTER)
        );

        return repaired == null
                ? requireDraft(id)
                : repaired;
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                message
        );
    }

    private Document requireDraft(String draftId) {
        if (draftId == null || draftId.isBlank()) {
            throw badRequest("草稿编号不能为空");
        }

        Document document = collection.find(
                eq("_id", draftId.strip())
        ).first();

        if (document == null) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "未找到对应草稿"
            );
        }

        return document;
    }

    private AppointmentDraftResponse toResponse(Document document) {
        String status = document.getString("status");

        // 数据库草稿仍为CONFIRMED，代表历史上已确认。
        // 页面状态从关联预约实时推导。
        if ("CONFIRMED".equals(status)) {
            AppointmentResponse appointment = appointmentService.findById(
                    document.getString("appointmentId")
            );

            if ("DEMO_CANCELLED".equals(appointment.status())) {
                status = "APPOINTMENT_CANCELLED";
            } else if (!"DEMO_CREATED".equals(appointment.status())) {
                throw conflict(
                        "关联预约状态异常，请检查后台记录"
                );
            }
        }

        String message = switch (status) {
            case "PENDING_CONFIRMATION" ->
                    "仅生成待确认草稿，尚未创建预约，请核对内容后再确认。";

            case "CONFIRMING" ->
                    "确认处理尚未完成，不能取消；"
                            + "可重试同一草稿的确认请求以继续处理。";

            case "CONFIRMED" ->
                    "已确认并创建本地演示预约，"
                            + "不代表真实企业客户预约成功。";

            case "APPOINTMENT_CANCELLED" ->
                    "关联的演示预约已取消，草稿与预约记录均保留；"
                            + "不能再次确认恢复，请按需新建草稿。";

            case "CANCELLED" ->
                    document.getString("failureReason") == null
                            ? "草稿已取消，不能再确认；"
                            + "如仍需预约，请重新创建草稿。"
                            : "确认失败，草稿已关闭："
                            + document.getString("failureReason");

            default ->
                    "草稿状态异常，请检查后台记录。";
        };

        return new AppointmentDraftResponse(
                document.getString("_id"),
                status,
                document.getString("customerId"),
                document.getString("service"),
                LocalDate.parse(document.getString("appointmentDate")),
                document.getString("timeZone"),
                document.getString("appointmentId"),
                message,
                toSession(document)
        );
    }

    private AppointmentSessionSelection toSession(Document document) {
        if (document.getString("sessionId") == null) return null;
        return new AppointmentSessionSelection(document.getString("sessionId"),
                document.getString("specialistId"), document.getString("specialistName"),
                document.getString("slotId"), document.getString("slotName"),
                document.getString("startTime"), document.getString("endTime"));
    }

    private String requireConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            throw badRequest("会话编号不能为空");
        }

        String normalizedId = conversationId.strip();

        if (normalizedId.length() > 128) {
            throw badRequest("会话编号不能超过 128 个字符");
        }

        return normalizedId;
    }

    private String normalize(String value) {
        return value == null ? "" : value.strip();
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(
                HttpStatus.BAD_REQUEST,
                message
        );
    }
}
