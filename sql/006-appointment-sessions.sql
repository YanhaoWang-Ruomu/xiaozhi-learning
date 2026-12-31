USE enterprise_support;
SET NAMES utf8mb4;

-- 先执行过005目录脚本，再创建本表。
-- 顾问和咨询时段组成唯一场次；每日总名额仍由 003 排班表控制。
CREATE TABLE IF NOT EXISTS demo_appointment_sessions (
    session_id BIGINT NOT NULL AUTO_INCREMENT,
    customer_id VARCHAR(64) NOT NULL,
    service VARCHAR(64) NOT NULL,
    appointment_date DATE NOT NULL,
    specialist_id VARCHAR(64) NOT NULL,
    slot_id VARCHAR(64) NOT NULL,
    total_capacity INT NOT NULL,
    PRIMARY KEY (session_id),
    UNIQUE KEY uk_demo_session (
        customer_id, service, appointment_date, specialist_id, slot_id
    ),
    CONSTRAINT fk_demo_session_specialist
        FOREIGN KEY (customer_id, service, specialist_id)
        REFERENCES demo_appointment_specialists (customer_id, service, specialist_id),
    CONSTRAINT fk_demo_session_slot
        FOREIGN KEY (customer_id, service, slot_id)
        REFERENCES demo_appointment_time_slots (customer_id, service, slot_id),
    CONSTRAINT ck_demo_session_capacity CHECK (total_capacity >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_bin;

-- 数据由后端启动时补齐。刚建表时为空是正常的。
SELECT COUNT(*) AS configured_sessions FROM demo_appointment_sessions;
