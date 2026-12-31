package com.ruomu.enterprisesupport.service;

import com.ruomu.enterprisesupport.dto.AppointmentSessionSelection;
import com.ruomu.enterprisesupport.dto.CreateAppointmentRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

// 由AppointmentService持有；写入方法必须在调用方MySQL事务内执行。
final class AppointmentSessionBookingService {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private final JdbcTemplate jdbc;
    private static final String SELECTION_SQL = """
            SELECT s.session_id, s.customer_id, s.service, s.appointment_date,
                   s.total_capacity, s.specialist_id, d.specialist_name, d.enabled AS specialist_enabled,
                   s.slot_id, t.slot_name, t.start_time, t.end_time, t.enabled AS slot_enabled
            FROM demo_appointment_sessions s
            JOIN demo_appointment_specialists d
              ON d.customer_id=s.customer_id AND d.service=s.service
             AND d.specialist_id=s.specialist_id
            JOIN demo_appointment_time_slots t
              ON t.customer_id=s.customer_id AND t.service=s.service
             AND t.slot_id=s.slot_id
            WHERE s.session_id=?
            """;

    AppointmentSessionBookingService(DataSource source) {
        jdbc = new JdbcTemplate(source);
        jdbc.queryForObject("SELECT COUNT(*) FROM demo_appointment_request_targets WHERE 1=0", Long.class);
        jdbc.queryForObject("SELECT COUNT(*) FROM demo_appointment_session_bookings WHERE 1=0", Long.class);
    }

    String normalizeId(String raw) {
        if (raw == null) return null;
        String id = raw.strip();
        if (!id.matches("[1-9][0-9]{0,18}")) throw badRequest("sessionId必须是有效的正整数编号");
        try { Long.parseLong(id); }
        catch (NumberFormatException e) { throw badRequest("sessionId超出范围"); }
        return id;
    }

    AppointmentSessionSelection forDraft(CreateAppointmentRequest request) {
        String id = normalizeId(request.sessionId());
        if (id == null) return null;
        Row row = read(id, false);
        String invalid = invalid(row, request);
        if (invalid != null) throw badRequest(invalid);
        return row.selection();
    }

    // 调用方已锁定同一个request_id，因此首次绑定与重试校验不会竞争。
    void bindTarget(String requestId, String sessionId) {
        var targets = jdbc.query("SELECT session_id FROM demo_appointment_request_targets WHERE request_id=?",
                (rs, n) -> rs.getString("session_id"), requestId);
        if (targets.isEmpty()) {
            jdbc.update("INSERT INTO demo_appointment_request_targets(request_id,session_id) VALUES (?,?)",
                    requestId, sessionId == null ? null : Long.valueOf(sessionId));
        } else if (!Objects.equals(targets.get(0), sessionId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "同一个 Idempotency-Key 不能用于不同的预约场次");
        }
    }

    Decision lockAndCheck(CreateAppointmentRequest request, AppointmentSessionSelection expected) {
        String id = normalizeId(request.sessionId());
        if (id == null) return new Decision(null, null);
        Row row = read(id, true);
        String invalid = invalid(row, request);
        if (invalid != null) return new Decision(null, invalid + "；请新建草稿。");
        if (expected != null && !expected.equals(row.selection())) {
            return new Decision(null, "技术顾问或时段信息已发生变化；请重新核对并新建草稿。");
        }
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM demo_appointment_session_bookings b
                JOIN demo_appointments a ON a.appointment_id=b.appointment_id
                WHERE b.session_id=? AND a.status='DEMO_CREATED'
                """, Long.class, Long.valueOf(id));
        if (Objects.requireNonNull(count) >= row.capacity()) {
            return new Decision(null, "该技术顾问时段名额已满；本次确认已拒绝，请重新选择场次并新建草稿。");
        }
        return new Decision(row.selection(), null);
    }

    void save(String appointmentId, AppointmentSessionSelection s) {
        if (s == null) return;
        jdbc.update("""
                INSERT INTO demo_appointment_session_bookings
                    (appointment_id,session_id,specialist_id,specialist_name,
                     slot_id,slot_name,start_time,end_time)
                VALUES (?,?,?,?,?,?,?,?)
                """, appointmentId, Long.valueOf(s.sessionId()), s.specialistId(), s.specialistName(),
                s.slotId(), s.slotName(), java.sql.Time.valueOf(s.startTime()),
                java.sql.Time.valueOf(s.endTime()));
    }

    AppointmentSessionSelection find(String appointmentId) {
        var list = jdbc.query("""
                SELECT session_id,specialist_id,specialist_name,slot_id,slot_name,start_time,end_time
                FROM demo_appointment_session_bookings WHERE appointment_id=?
                """, (rs, n) -> selection(rs), appointmentId);
        return list.isEmpty() ? null : list.get(0);
    }

    private Row read(String id, boolean lock) {
        var rows = jdbc.query(SELECTION_SQL + (lock ? " FOR UPDATE" : ""),
                (rs, n) -> new Row(rs.getString("customer_id"), rs.getString("service"),
                        rs.getDate("appointment_date").toLocalDate(), rs.getInt("total_capacity"),
                        rs.getInt("specialist_enabled") == 1 && rs.getInt("slot_enabled") == 1,
                        selection(rs)), Long.valueOf(id));
        return rows.isEmpty() ? null : rows.get(0);
    }

    private String invalid(Row row, CreateAppointmentRequest request) {
        if (row == null) return "未找到该演示场次";
        if (!row.customer().equals(request.customerId().strip())
                || !row.service().equals(request.service().strip())
                || !row.date().equals(request.appointmentDate())) {
            return "场次与企业客户、服务类型或咨询日期不一致";
        }
        if (!row.enabled()) return "该场次的技术顾问或时段已停用";
        return null;
    }

    private AppointmentSessionSelection selection(ResultSet rs) throws SQLException {
        return new AppointmentSessionSelection(rs.getString("session_id"),
                rs.getString("specialist_id"), rs.getString("specialist_name"),
                rs.getString("slot_id"), rs.getString("slot_name"),
                rs.getObject("start_time", LocalTime.class).format(TIME),
                rs.getObject("end_time", LocalTime.class).format(TIME));
    }

    private ResponseStatusException badRequest(String text) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, text);
    }

    record Decision(AppointmentSessionSelection selection, String rejection) {}
    private record Row(String customer, String service, LocalDate date,
                       int capacity, boolean enabled, AppointmentSessionSelection selection) {}
}