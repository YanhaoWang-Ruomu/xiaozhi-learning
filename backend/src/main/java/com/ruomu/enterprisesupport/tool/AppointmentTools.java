package com.ruomu.enterprisesupport.tool;

import com.ruomu.enterprisesupport.dto.AppointmentDraftResponse;
import com.ruomu.enterprisesupport.dto.AppointmentRuleResponse;
import com.ruomu.enterprisesupport.dto.AppointmentScheduleResponse;
import com.ruomu.enterprisesupport.dto.AppointmentSessionResponse;
import com.ruomu.enterprisesupport.dto.CreateAppointmentRequest;
import com.ruomu.enterprisesupport.service.OwnedAppointmentService;
import com.ruomu.enterprisesupport.service.AppointmentRuleService;
import com.ruomu.enterprisesupport.service.AppointmentScheduleService;
import com.ruomu.enterprisesupport.service.AppointmentSessionService;
import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolMemoryId;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

@Component
public class AppointmentTools {

    private final AppointmentRuleService ruleService;
    private final OwnedAppointmentService draftService;
    private final AppointmentScheduleService scheduleService;
    private final AppointmentSessionService sessionService;
    private final com.ruomu.enterprisesupport.service.AppointmentQueryContext queryContext;

    public AppointmentTools(
            AppointmentRuleService ruleService,
            OwnedAppointmentService draftService,
            AppointmentScheduleService scheduleService,
            AppointmentSessionService sessionService,
            com.ruomu.enterprisesupport.service.AppointmentQueryContext queryContext) {

        this.ruleService = ruleService;
        this.draftService = draftService;
        this.scheduleService = scheduleService;
        this.sessionService = sessionService;
        this.queryContext = queryContext;
    }

    @Tool("""
            查询本地教学配置中的企业客户预约规则。
            用户明确提供非空企业客户编号时即可查询，包括 UNKNOWN 等未知编号。
            不根据编号格式自行判断企业客户是否存在。
            如果用户没有提供企业客户编号，应先询问。
            DEMO_DATA 表示虚构的演示资料，不是真实企业客户官方信息。
            NO_DATA 表示本地没有资料，不代表企业客户编号无效。
            此工具没有实时企业客户信息或实时名额查询能力。
            """)
    public AppointmentRuleResponse queryAppointmentRule(
            @P("用户明确提供的企业客户编号") String customerId) {
        return com.ruomu.enterprisesupport.observability.AiTelemetry.call("tool.queryAppointmentRule", () -> {

        if (customerId == null || customerId.isBlank()) {
            return new AppointmentRuleResponse(
                    "INVALID_INPUT",
                    null,
                    null,
                    null,
                    null,
                    null,
                    "无已配置资料",
                    "请先提供企业客户编号。"
            );
        }

        AppointmentRuleResponse response = ruleService.findRule(
                customerId.strip()
        );

        System.out.println(
                "[AppointmentTools] queryAppointmentRule 已执行，状态="
                        + response.status()
        );

        return response;

        });
    }

    @Tool("""
            查询本地虚构企业客户未来三天按日期汇总的演示名额。
            此工具不提供具体技术顾问、时段或场次编号。
            需要技术顾问时段或准备草稿时，应使用 queryAppointmentSessions。
            用户必须明确提供企业客户编号和服务类型；缺少时先询问，不擅自补全。
            包括未知编号在内，都应依据工具结果回答，不自行猜测是否存在。
            DEMO_DATA 仅代表本地演示数据，不是真实企业客户名额。
            referenceRemaining 是总名额减去未取消预约数后的参考值。
            每日总余量不代表某个技术顾问时段有余量，不能据此承诺某场次可约。
            草稿不锁定名额；本工具不创建草稿，不确认或取消预约。
            NO_DATA 表示没有配置排班，不等于满额或企业客户不存在。
            返回空白或失败时不编造日期、名额和剩余数量。
            """)
    public AppointmentScheduleResponse queryAppointmentSchedules(
            @P("用户明确提供的企业客户编号") String customerId,
            @P("用户明确提供的服务类型") String service) {
        return com.ruomu.enterprisesupport.observability.AiTelemetry.call("tool.queryAppointmentSchedules", () -> {

        AppointmentScheduleResponse response =
                scheduleService.findSchedules(customerId, service);

        System.out.println(
                "[AppointmentTools] queryAppointmentSchedules 已执行，状态="
                        + response.status()
        );

        return response;

        });
    }

    @Tool("""
            查询本地虚构企业客户未来三天的具体技术顾问、时段、场次编号及参考余量。
            企业客户编号和服务类型必须来自用户明确提供的信息；未知编号也按工具结果回答。
            返回 data.sessions 及 queryReceipt；后者是本轮一次性查询凭据，生成草稿时必须原样传入。
            sessionId 是草稿所需场次编号，不是预约编号。
            只展示用户所问日期、技术顾问或时段；信息不足时请用户选择，不替用户决定。
            DEMO_DATA 是虚构教学数据，NO_DATA 是没有配置资料，不等于满额。
            referenceRemaining 是场次剩余与当天共享剩余的较小值；查询不预留名额。
            AVAILABLE 表示查询时可申请，不保证最终成功。
            NOT_RELEASED 表示尚未开放确认，可准备有余量的草稿但不能确认。
            FULL 表示满额，NO_SCHEDULE 表示缺少当天总排班，不创建对应草稿。
            不从文档、旧消息或示例中编造技术顾问、时段、场次编号和余量。
            QUERY_FAILED 表示查询失败，余量与排班均未知；不是 NO_DATA，也不是 FULL。
            查询失败后本轮停止，不重试、不创建草稿、不推测无排班、满额或其他原因。
            此工具只查询本地数据，不创建草稿，不确认或取消预约。
            """)
    public Map<String, Object> queryAppointmentSessions(
            @P("用户明确提供的企业客户编号") String customerId,
            @P("用户明确提供的服务类型") String service,
            @ToolMemoryId String conversationId) {
        return com.ruomu.enterprisesupport.observability.AiTelemetry.call("tool.queryAppointmentSessions", () -> {
        String turn = queryContext.turn(conversationId);
        queryContext.failed(conversationId, turn);
        try {
            AppointmentSessionResponse response =
                    sessionService.findSessions(customerId, service);
            System.out.println("[AppointmentTools] queryAppointmentSessions 已执行，状态="
                    + response.status());
            String receipt = "DEMO_DATA".equals(response.status())
                    ? queryContext.issued(conversationId, turn, customerId, service) : null;
            if (receipt == null) return Map.of("status", response.status(), "data", response);
            return Map.of("status", response.status(), "data", response, "queryReceipt", receipt);
        } catch (RuntimeException exception) {
            return queryFailure(exception);
        }

        });
    }

    @Tool("""
            为用户明确选择的具体场次创建待确认的本地演示预约草稿。
            仅在用户明确要求准备预约，并已选择企业客户、服务类型、日期、技术顾问和时段时调用。
            本轮必须先调用 queryAppointmentSessions，不能跳过或复用上一轮查询结果。
            只有本轮查询成功且匹配场次有余量时才调用本工具；QUERY_FAILED 时停止，不尝试创建。
            sessionId 必须取自本轮匹配用户明确选择的结果。
            用户未指定技术顾问或时段时先询问，不能自动选第一个；不要求用户手填内部编号。
            当前仅支持 DEMO001、OCI技术咨询以及业务日期范围内的演示场次。
            appointmentDate 使用 yyyy-MM-dd；明确的明天、后天、大后天按本轮服务器日期表换算。
            不根据电脑本地日期或历史消息自行推算；含糊日期需要用户澄清。
            不擅自补全企业客户、服务类型、技术顾问、时段，不改用按日期预约绕过场次校验。
            未开放确认但有余量时可准备草稿；满额或缺少排班时不能创建。
            仅 PENDING_CONFIRMATION 表示草稿生成成功，尚未预约且不占用名额。
            INVALID_INPUT 表示没有创建草稿，应说明原因并请用户重新选择。
            此工具不能确认或取消；最终仍由用户核对网页详情并点击独立确认按钮。
            会话编号由程序自动传入，不向用户询问，不由模型指定。
            """)
    public Map<String, Object> createAppointmentDraft(
            @P("用户明确选择的企业客户编号") String customerId,
            @P("用户明确选择的服务类型") String service,
            @P("具体预约日期，yyyy-MM-dd；明确相对日期按本轮服务器日期表换算") String appointmentDate,
            @P("从最新场次查询结果中取得、匹配用户所选日期技术顾问时段的sessionId") String sessionId,
            @P("本轮 queryAppointmentSessions 成功返回的 queryReceipt，一次性凭据；旧轮次无效") String queryReceipt,
            @ToolMemoryId String conversationId) {
        return com.ruomu.enterprisesupport.observability.AiTelemetry.call("tool.createAppointmentDraft", () -> {

        if (conversationId == null || conversationId.isBlank()) {
            return invalidInput(
                    "当前请求缺少会话编号，请检查聊天接口配置。"
            );
        }

        if (customerId == null || customerId.isBlank()
                || service == null || service.isBlank()
                || appointmentDate == null || appointmentDate.isBlank()
                || sessionId == null || sessionId.isBlank()) {

            return invalidInput(
                    "请先查询场次并明确选择企业客户、服务类型、日期、技术顾问和时段；不能缺少场次编号。"
            );
        }

        if (!queryContext.consume(conversationId, queryReceipt, customerId, service)) {
            return Map.of("status", "QUERY_REQUIRED",
                    "message", "缺少本轮有效查询凭据，未创建草稿。先调用 queryAppointmentSessions 重新核对场次；只有成功且有余量时才能使用新的 queryReceipt 创建。");
        }
        String target = sessionId.strip();
        if (!target.matches("[1-9][0-9]{0,18}")) {
            return invalidInput("场次编号格式错误，请重新查询并选择，不能自行编造编号。");
        }
        try {
            Long.parseLong(target);
        } catch (NumberFormatException exception) {
            return invalidInput("场次编号超出范围，请重新查询场次。");
        }
        if (!appointmentDate.strip().matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) {
            return invalidInput("预约日期格式不正确，请使用 yyyy-MM-dd。");
        }

        LocalDate date;

        try {
            date = LocalDate.parse(appointmentDate.strip());
        } catch (DateTimeParseException exception) {
            return invalidInput(
                    "预约日期格式不正确，请使用 yyyy-MM-dd。"
            );
        }

        try {
            // 在真正创建草稿前重新核对当前窗口和场次，查询不占用名额。
            AppointmentSessionResponse response;
            try {
                response = sessionService.findSessions(customerId, service);
            } catch (RuntimeException exception) {
                // This read happens before any draft write; failures must not imply no data.
                return queryFailure(exception);
            }
            var selected = response.sessions().stream()
                    .filter(item -> target.equals(item.sessionId()) && date.equals(item.appointmentDate()))
                    .findFirst().orElse(null);
            if (selected == null) {
                return invalidInput("该场次与企业客户、服务类型或日期不匹配，或已不在当前可选窗口；请重新查询并选择。");
            }
            if (!response.bookingEnabled()
                    || !("AVAILABLE".equals(selected.bookingStatus())
                    || "NOT_RELEASED".equals(selected.bookingStatus()))
                    || selected.referenceRemaining() <= 0) {
                return invalidInput("该场次当前无可用名额或缺少排班，请重新查询并选择其他场次。");
            }

            var input = queryContext.input(conversationId);
            var explicit = input == null ? null : input.selected(response.sessions());
            if (input == null || !customerId.strip().equals(input.customer())
                    || !service.strip().equals(input.service()) || explicit == null
                    || !target.equals(explicit.sessionId()) || !date.equals(explicit.appointmentDate())) {
                return Map.of("status", "SELECTION_REQUIRED",
                        "message", "本轮原始需求没有明确选择该企业客户、服务类型、日期、技术顾问和时段，未创建草稿。请明确选择后再准备。");
            }

            AppointmentDraftResponse draft = draftService.createFromChat(
                    new CreateAppointmentRequest(
                            customerId,
                            service,
                            date,
                            target
                    ),
                    conversationId
            );

            System.out.println(
                    "[AppointmentTools] createAppointmentDraft 已执行，状态="
                            + draft.status()
                            + "，草稿编号="
                            + draft.draftId()
            );

            return Map.of(
                    "status", draft.status(),
                    "draft", draft
            );

        } catch (ResponseStatusException exception) {
            if (exception.getStatusCode().value() != 400) {
                throw exception;
            }

            String reason = exception.getReason();

            return invalidInput(
                    reason == null
                            ? "预约参数不符合演示规则。"
                            : reason
            );
        }

        });
    }

    private Map<String, Object> queryFailure(RuntimeException exception) {
        if (exception instanceof ResponseStatusException response) {
            int code = response.getStatusCode().value();
            if (code == 400) return invalidInput(response.getReason() == null
                    ? "请提供企业客户编号和服务类型。" : response.getReason());
            if (code < 500) throw response; // Preserve authorization and conflict handling.
        }
        io.opentelemetry.api.trace.Span.current()
                .setStatus(io.opentelemetry.api.trace.StatusCode.ERROR)
                .setAttribute("error.type", exception.getClass().getSimpleName());
        org.slf4j.LoggerFactory.getLogger(AppointmentTools.class)
                .warn("APPOINTMENT_SESSION_QUERY_FAILED errorType={}", exception.getClass().getSimpleName());
        return Map.of(
                "status", "QUERY_FAILED",
                "availability", "UNKNOWN",
                "retryInCurrentTurn", false,
                "message", "演示排班查询暂时失败，当前无法核实技术顾问、时段和余量。本轮停止办理，未创建草稿。不能据此判断没有排班、满额或其他原因；可稍后重新发起查询。"
        );
    }

    private Map<String, Object> invalidInput(String message) {
        System.out.println(
                "[AppointmentTools] 输入校验未通过，未创建草稿，原因="
                        + message
        );

        return Map.of(
                "status", "INVALID_INPUT",
                "message", message
        );
    }
}