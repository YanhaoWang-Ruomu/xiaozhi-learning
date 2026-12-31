USE enterprise_support;

CREATE TABLE IF NOT EXISTS demo_appointment_schedules (
    customer_id VARCHAR(64) NOT NULL,
    service VARCHAR(64) NOT NULL,
    appointment_date DATE NOT NULL,
    total_capacity INT NOT NULL,

    PRIMARY KEY (customer_id, service, appointment_date),

    CONSTRAINT ck_demo_schedule_capacity
    CHECK (total_capacity >= 0)
) ENGINE=InnoDB
    DEFAULT CHARSET=utf8mb4
    COLLATE=utf8mb4_0900_bin;

-- AppointmentScheduleMaintenanceTask 在启动及每日按 Australia/Melbourne 当地日期生成排班，兼容夏令时。
