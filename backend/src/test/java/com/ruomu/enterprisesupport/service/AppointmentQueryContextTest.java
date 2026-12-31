package com.ruomu.enterprisesupport.service;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AppointmentQueryContextTest {
    private final AppointmentQueryContext context=new AppointmentQueryContext();
    private String issue(String id) {
        context.begin(id); return context.issued(id,context.turn(id),"DEMO001","OCI技术咨询");
    }
    @Test void noTurnCannotIssueOrConsume() {
        assertNull(context.issued("a",null,"DEMO001","OCI技术咨询"));
        assertFalse(context.consume("a","invented","DEMO001","OCI技术咨询"));
    }
    @Test void validReceiptIsSingleUse() {
        String receipt=issue("a");
        assertTrue(context.consume("a",receipt,"DEMO001","OCI技术咨询"));
        assertFalse(context.consume("a",receipt,"DEMO001","OCI技术咨询"));
    }
    @Test void nextTurnInvalidatesPreviousReceipt() {
        String receipt=issue("a");context.begin("a");
        assertFalse(context.consume("a",receipt,"DEMO001","OCI技术咨询"));
    }
    @Test void receiptsCannotCrossConversationOrTarget() {
        String receipt=issue("a");context.begin("b");
        assertFalse(context.consume("b",receipt,"DEMO001","OCI技术咨询"));
        assertFalse(context.consume("a",receipt,"OTHER","OCI技术咨询"));
        assertFalse(context.consume("a",receipt,"DEMO001","MySQL咨询"));
        assertTrue(context.consume("a",receipt,"DEMO001","OCI技术咨询"));
    }
    @Test void failedQueryRevokesOldReceipt() {
        String receipt=issue("a");context.failed("a",context.turn("a"));
        assertFalse(context.consume("a",receipt,"DEMO001","OCI技术咨询"));
    }
    @Test void staleAsyncQueryCannotIssueForNewTurnOrRevokeNewReceipt() {
        issue("a");String oldTurn=context.turn("a");
        String latest=issue("a");
        assertNull(context.issued("a",oldTurn,"DEMO001","OCI技术咨询"));
        context.failed("a",oldTurn);
        assertTrue(context.consume("a",latest,"DEMO001","OCI技术咨询"));
    }
    @Test void expiryUsesClockAndFailsClosed() {
        Clock clock=mock(Clock.class);Instant now=Instant.parse("2026-10-08T00:00:00Z");
        when(clock.instant()).thenReturn(now);
        var timed=new AppointmentQueryContext(clock);timed.begin("a");
        String receipt=timed.issued("a",timed.turn("a"),"DEMO001","OCI技术咨询");
        when(clock.instant()).thenReturn(now.plusSeconds(91));
        assertFalse(timed.consume("a",receipt,"DEMO001","OCI技术咨询"));
        assertNull(timed.turn("a"));
    }
}
