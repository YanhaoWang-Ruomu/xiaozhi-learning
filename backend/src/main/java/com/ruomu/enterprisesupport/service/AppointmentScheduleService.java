package com.ruomu.enterprisesupport.service;

import com.ruomu.enterprisesupport.dto.AppointmentScheduleResponse;
import com.ruomu.enterprisesupport.dto.AppointmentScheduleResponse.ScheduleItem;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
public class AppointmentScheduleService {

    private final JdbcTemplate jdbcTemplate;

    public AppointmentScheduleService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public AppointmentScheduleResponse findSchedules(
            String customerId,
            String service) {

        return findSchedulesAt(
                customerId,
                service,
                Instant.now()
        );
    }

    // 测试可传入固定时间；HTTP接口始终使用服务器当前时间。
    AppointmentScheduleResponse findSchedulesAt(
            String customerId,
            String service,
            Instant now) {

        LocalDate today = AppointmentBookingPolicy.businessDate(now);
        String id = customerId == null ? "" : customerId.strip();
        String serviceName = service == null ? "" : service.strip();

        if (id.isEmpty() || serviceName.isEmpty()) {
            return response(
                    "INVALID_INPUT",
                    id,
                    serviceName,
                    today,
                    List.of(),
                    "请提供企业客户编号和服务类型。"
            );
        }

        if (id.length() > 64 || serviceName.length() > 64) {
            return response(
                    "INVALID_INPUT",
                    id,
                    serviceName,
                    today,
                    List.of(),
                    "企业客户编号和服务类型分别不能超过64个字符。"
            );
        }

        List<ScheduleItem> items = jdbcTemplate.query("""
                SELECT s.appointment_date, s.total_capacity,
                       COUNT(a.appointment_id) AS active_count
                FROM demo_appointment_schedules s
                LEFT JOIN demo_appointments a
                  ON a.customer_id = s.customer_id
                 AND a.service = s.service
                 AND a.appointment_date = s.appointment_date
                 AND a.status = 'DEMO_CREATED'
                WHERE s.customer_id = ? AND s.service = ?
                  AND s.appointment_date BETWEEN ? AND ?
                GROUP BY s.customer_id, s.service,
                         s.appointment_date, s.total_capacity
                ORDER BY s.appointment_date
                """,
                (rs, rowNum) -> {
                    int capacity = rs.getInt("total_capacity");
                    long activeCount = rs.getLong("active_count");
                    LocalDate date = rs.getDate("appointment_date").toLocalDate();

                    long remaining = Math.max(
                            0L,
                            capacity - activeCount
                    );

                    String bookingStatus =
                            !AppointmentBookingPolicy.isReleased(date, now)
                                    ? "NOT_RELEASED"
                                    : remaining == 0
                                    ? "FULL"
                                    : "AVAILABLE";

                    return new ScheduleItem(
                            date,
                            capacity,
                            activeCount,
                            remaining,
                            AppointmentBookingPolicy.releaseAt(date)
                                    .toOffsetDateTime()
                                    .toString(),
                            bookingStatus,
                            "AVAILABLE".equals(bookingStatus)
                    );
                },
                id,
                serviceName,
                Date.valueOf(today.plusDays(1)),
                Date.valueOf(
                        today.plusDays(AppointmentBookingPolicy.ADVANCE_DAYS)
                )
        );

        if (items.isEmpty()) {
            return response(
                    "NO_DATA",
                    id,
                    serviceName,
                    today,
                    items,
                    "本地未配置该企业客户、服务类型在未来"
                            + AppointmentBookingPolicy.ADVANCE_DAYS
                            + "天的演示排班。"
                            + "这不代表真实企业客户不存在或已经满额。"
            );
        }

        return response(
                "DEMO_DATA",
                id,
                serviceName,
                today,
                items,
                "仅为本地虚构演示排班。"
                        + "参考剩余数量=max(总名额-未取消预约数,0)。"
                        + "每个咨询日期提前"
                        + AppointmentBookingPolicy.ADVANCE_DAYS
                        + "天、墨尔本时间"
                        + AppointmentBookingPolicy.RELEASE_TIME
                        + "开放。"
                        + "NOT_RELEASED为未开放确认，即使参考剩余大于0也不能确认；"
                        + "FULL为满额。"
                        + "AVAILABLE和bookable=true仅代表查询时可申请，"
                        + "查询不预留名额。"
                        + "草稿不占名额，确认时由后台再次校验开放确认时间与名额。"
                        + "查询不锁定名额，不保证能够预约，不代表真实企业客户名额。"
        );
    }

    private AppointmentScheduleResponse response(
            String status,
            String customerId,
            String service,
            LocalDate today,
            List<ScheduleItem> items,
            String message) {

        return new AppointmentScheduleResponse(
                status,
                customerId,
                service,
                today,
                AppointmentBookingPolicy.ZONE.getId(),
                true,
                List.copyOf(items),
                message
        );
    }
}