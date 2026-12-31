package com.ruomu.enterprisesupport.service;

import com.ruomu.enterprisesupport.dto.AppointmentCatalogResponse;
import com.ruomu.enterprisesupport.dto.AppointmentCatalogResponse.SpecialistItem;
import com.ruomu.enterprisesupport.dto.AppointmentCatalogResponse.TimeSlotItem;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
public class AppointmentCatalogService {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss");

    private final JdbcTemplate jdbc;

    public AppointmentCatalogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public AppointmentCatalogResponse findCatalog(
            String customerId,
            String service) {

        String id = requireText(customerId, "customerId");
        String serviceName = requireText(service, "service");

        List<SpecialistItem> specialists = jdbc.query("""
                SELECT specialist_id, specialist_name
                FROM demo_appointment_specialists
                WHERE customer_id = ?
                  AND service = ?
                  AND enabled = 1
                ORDER BY sort_order, specialist_id
                """,
                (rs, rowNum) -> new SpecialistItem(
                        rs.getString("specialist_id"),
                        rs.getString("specialist_name")
                ),
                id,
                serviceName
        );

        List<TimeSlotItem> slots = jdbc.query("""
                SELECT slot_id, slot_name, start_time, end_time
                FROM demo_appointment_time_slots
                WHERE customer_id = ?
                  AND service = ?
                  AND enabled = 1
                ORDER BY sort_order, slot_id
                """,
                (rs, rowNum) -> new TimeSlotItem(
                        rs.getString("slot_id"),
                        rs.getString("slot_name"),
                        rs.getObject("start_time", LocalTime.class)
                                .format(TIME_FORMAT),
                        rs.getObject("end_time", LocalTime.class)
                                .format(TIME_FORMAT)
                ),
                id,
                serviceName
        );

        boolean complete =
                !specialists.isEmpty() && !slots.isEmpty();

        String message = complete
                ? "仅为本地虚构演示目录；技术顾问与时段列表不代表具体日期的排班或可用名额。"
                + "本接口不创建草稿、不办理预约、不预留名额。"
                : "该企业客户、服务类型的启用技术顾问或时段目录尚未配置完整。"
                + "这不代表真实企业客户没有技术顾问或名额。";

        return new AppointmentCatalogResponse(
                complete ? "DEMO_DATA" : "NO_DATA",
                id,
                serviceName,
                AppointmentBookingPolicy.ZONE.getId(),
                List.copyOf(specialists),
                List.copyOf(slots),
                message
        );
    }

    private String requireText(String value, String field) {
        String normalized =
                value == null ? "" : value.strip();

        if (normalized.isEmpty() || normalized.length() > 64) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    field + " 不能为空，且不能超过64个字符"
            );
        }

        return normalized;
    }
}