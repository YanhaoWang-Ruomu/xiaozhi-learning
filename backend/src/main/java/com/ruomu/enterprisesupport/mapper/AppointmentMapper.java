package com.ruomu.enterprisesupport.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.ruomu.enterprisesupport.entity.AppointmentEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;

@Mapper
public interface AppointmentMapper
        extends BaseMapper<AppointmentEntity> {

    @Select("""
            SELECT total_capacity
            FROM demo_appointment_schedules
            WHERE customer_id = #{customerId}
              AND service = #{service}
              AND appointment_date = #{appointmentDate}
            FOR UPDATE
            """)
    Integer lockCapacity(
            @Param("customerId") String customerId,
            @Param("service") String service,
            @Param("appointmentDate") LocalDate appointmentDate
    );

    @Select("""
            SELECT COUNT(*)
            FROM demo_appointments
            WHERE customer_id = #{customerId}
              AND service = #{service}
              AND appointment_date = #{appointmentDate}
              AND status = 'DEMO_CREATED'
            """)
    long countActive(
            @Param("customerId") String customerId,
            @Param("service") String service,
            @Param("appointmentDate") LocalDate appointmentDate
    );

    @Update("""
            UPDATE demo_appointments
            SET status = 'DEMO_CANCELLED',
                cancelled_at = #{cancelledAt}
            WHERE appointment_id = #{id}
              AND status = 'DEMO_CREATED'
            """)
    int cancelIfActive(
            @Param("id") String id,
            @Param("cancelledAt") String cancelledAt
    );
}