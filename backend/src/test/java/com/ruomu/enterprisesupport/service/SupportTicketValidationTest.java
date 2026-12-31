package com.ruomu.enterprisesupport.service;

import com.ruomu.enterprisesupport.service.SupportTicketService.Draft;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

import static com.ruomu.enterprisesupport.service.SupportTicketService.validate;
import static org.junit.jupiter.api.Assertions.*;

class SupportTicketValidationTest {
    private static Draft sample(String product, String description) {
        return new Draft("request-1234", product, "ACCESS", "MEDIUM", "  测试环境登录失败  ", description);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OCI", "DATABASE", "MYSQL", "FUSION"})
    void acceptsProductAndTrimsText(String product) {
        Draft d = validate(sample(product, "   密码重置后仍无法登录，请问如何联系授权管理员？  "));
        assertEquals(product, d.product());
        assertEquals("测试环境登录失败", d.title());
        assertEquals("密码重置后仍无法登录，请问如何联系授权管理员？", d.description());
    }

    @ParameterizedTest
    @ValueSource(strings = {"password: hidden", "密码=hidden", "API-Key：hidden", "access_token = hidden",
            "{\"passwd\":\"hidden\"}", "Bearer hidden", "-----BEGIN RSA PRIVATE KEY-----",
            "jdbc:oracle:thin:demo", "mongodb+srv://demo", "mysql://hidden", "postgresql://hidden"})
    void rejectsCredentialsAndConnectionStringsWithoutEcho(String text) {
        var e = assertThrows(ResponseStatusException.class, () -> validate(sample("OCI", text)));
        assertEquals(400, e.getStatusCode().value());
        assertFalse(e.getMessage().contains(text));
    }

    @Test
    void rejectsInvalidOrOversizedInput() {
        assertThrows(ResponseStatusException.class, () -> validate(null));
        for (Draft draft : new Draft[]{
                sample("UNKNOWN", "demo"), sample("OCI", "x".repeat(1501)), sample("OCI", "  "),
                new Draft("!short", "MYSQL", "ACCESS", "HIGH", "标题", "demo"),
                new Draft("request-123", "OCI", "UNKNOWN", "LOW", "标题", "demo"),
                new Draft("request-123", "OCI", "ACCESS", "UNKNOWN", "标题", "demo"),
                new Draft("request-123", "OCI", "ACCESS", "HIGH", "x".repeat(121), "demo"),
                new Draft("request-123", "OCI", "ACCESS", "HIGH", "secret_key=hidden", "demo")
        }) {
            var e = assertThrows(ResponseStatusException.class, () -> validate(draft));
            assertEquals(400, e.getStatusCode().value());
        }
        assertDoesNotThrow(() -> validate(sample("OCI", "x".repeat(1500))));
    }
}
