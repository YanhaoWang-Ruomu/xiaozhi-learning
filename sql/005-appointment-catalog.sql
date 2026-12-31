USE enterprise_support;
SET NAMES utf8mb4;

-- 本文件只增加目录，不修改已有排班、预约或草稿。
CREATE TABLE IF NOT EXISTS demo_appointment_specialists (
    customer_id VARCHAR(64) NOT NULL,
    service VARCHAR(64) NOT NULL,
    specialist_id VARCHAR(64) NOT NULL,
    specialist_name VARCHAR(64) NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    sort_order INT NOT NULL DEFAULT 0,

    PRIMARY KEY (customer_id, service, specialist_id),

    CONSTRAINT ck_demo_specialist_enabled
    CHECK (enabled IN (0, 1))
) ENGINE=InnoDB
    DEFAULT CHARSET=utf8mb4
    COLLATE=utf8mb4_0900_bin;

CREATE TABLE IF NOT EXISTS demo_appointment_time_slots (
    customer_id VARCHAR(64) NOT NULL,
    service VARCHAR(64) NOT NULL,
    slot_id VARCHAR(64) NOT NULL,
    slot_name VARCHAR(64) NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    enabled TINYINT NOT NULL DEFAULT 1,
    sort_order INT NOT NULL DEFAULT 0,

    PRIMARY KEY (customer_id, service, slot_id),

    CONSTRAINT ck_demo_slot_enabled
    CHECK (enabled IN (0, 1)),

    CONSTRAINT ck_demo_slot_time CHECK (
                                           start_time >= '00:00:00'
                                           AND start_time < end_time
                                           AND end_time <= '23:59:59'
                                       )
) ENGINE=InnoDB
    DEFAULT CHARSET=utf8mb4
    COLLATE=utf8mb4_0900_bin;

START TRANSACTION;

-- 以下人员和时间均为虚构教学资料。
-- 重复执行时保留已有名称、启停状态和排序，不覆盖手工调整。
INSERT INTO demo_appointment_specialists (
    customer_id,
    service,
    specialist_id,
    specialist_name,
    enabled,
    sort_order
)
VALUES
    ('DEMO001', 'OCI技术咨询', 'EXP001', '演示技术顾问甲', 1, 10),
    ('DEMO001', 'OCI技术咨询', 'EXP002', '演示技术顾问乙', 1, 20)
    ON DUPLICATE KEY UPDATE
                         specialist_id = demo_appointment_specialists.specialist_id;

INSERT INTO demo_appointment_time_slots (
    customer_id,
    service,
    slot_id,
    slot_name,
    start_time,
    end_time,
    enabled,
    sort_order
)
VALUES
    (
        'DEMO001', 'OCI技术咨询', 'AM', '上午',
        '08:00:00', '12:00:00', 1, 10
    ),
    (
        'DEMO001', 'OCI技术咨询', 'PM', '下午',
        '14:00:00', '17:00:00', 1, 20
    )
    ON DUPLICATE KEY UPDATE
                         slot_id = demo_appointment_time_slots.slot_id;

COMMIT;

SELECT
    customer_id,
    service,
    specialist_id,
    specialist_name,
    enabled
FROM demo_appointment_specialists
WHERE customer_id = 'DEMO001'
  AND service = 'OCI技术咨询'
ORDER BY sort_order, specialist_id;

SELECT
    customer_id,
    service,
    slot_id,
    slot_name,
    start_time,
    end_time,
    enabled
FROM demo_appointment_time_slots
WHERE customer_id = 'DEMO001'
  AND service = 'OCI技术咨询'
ORDER BY sort_order, slot_id;
