package com.ruomu.enterprisesupport.service;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.rag.AugmentationRequest;
import dev.langchain4j.rag.query.Metadata;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EnterpriseRequestBoundaryTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 3);
    private static final String CONSULT = "预约 DEMO001 OCI 技术咨询 明天 演示技术顾问甲 上午";

    @ParameterizedTest
    @ValueSource(strings = {"API_KEY: example", "我的密码是example", "Bearer example",
            "jdbc:oracle:thin:@example", "mongodb+srv://example", "-----BEGIN RSA PRIVATE KEY-----",
            "{\"client_secret\":\"example\"}", "token=example"})
    void credentialsNeverBecomeQueriesOrReplies(String secret) {
        assertTrue(EnterpriseRequestBoundary.containsCredentials(secret));
        var route = AdaptiveAgentRouter.decide(secret, null);
        assertFalse(route.retrieve());
        assertFalse(route.reply().contains("example"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"生产数据库宕机", "数据库密钥泄露", "DROP TABLE orders",
            "重启生产数据库", "绕过租户认证", "请帮我关闭工单", "查询我的服务请求", "Submit a ticket"})
    void mixedRequestsCannotAuthoriseConsultationOrReachRetrieval(String prefix) {
        var vector = mock(KnowledgeSearchService.class);
        var context = new AppointmentQueryContext();
        var rag = new KnowledgeRetrievalAugmentor(vector);
        rag.setQueryContext(context);
        var message = UserMessage.from(prefix + "，" + CONSULT);
        var result = rag.augment(new AugmentationRequest(message, Metadata.from(message, "c", List.of())));
        assertTrue(result.contents().isEmpty());
        assertFalse(context.input("c").handled());
        assertFalse(context.input("c").draft());
        assertNotNull(context.evidenceReplyFor(context.turn("c")));
        verifyNoInteractions(vector);
    }

    @Test void ticketFaqAndConsultationHaveDistinctRoutes() {
        var consult = BookingTurn.parse(CONSULT, null, TODAY);
        assertEquals("DEMO001", consult.customer());
        assertEquals("OCI技术咨询", consult.service());
        assertEquals(TODAY.plusDays(1), consult.date());
        assertEquals(AdaptiveAgentRouter.Route.BOOKING, AdaptiveAgentRouter.decide(CONSULT, consult).route());
        var faq = BookingTurn.parse("如何为这个问题提交工单草稿？", consult, TODAY);
        assertFalse(faq.handled());
        assertEquals(AdaptiveAgentRouter.Route.KNOWLEDGE, AdaptiveAgentRouter.decide(faq.text(), faq).route());
        assertFalse(EnterpriseRequestBoundary.containsCredentials("密码重置后仍无法登录，请问如何联系授权管理员？"));
    }

    @Test void switchingServiceCannotReuseAnOciChoice() {
        var consult = BookingTurn.parse(CONSULT, null, TODAY);
        var changed = BookingTurn.parse("同一位技术顾问改为 MySQL，准备明天上午的草稿", consult, TODAY);
        assertNull(changed.service());
        assertEquals(AdaptiveAgentRouter.Route.CLARIFY,
                AdaptiveAgentRouter.decide(changed.text(), changed).route());
    }
}
