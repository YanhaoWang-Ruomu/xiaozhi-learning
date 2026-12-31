package com.ruomu.enterprisesupport.service;

import com.ruomu.enterprisesupport.dto.AppointmentRuleResponse;
import org.springframework.stereotype.Service;

@Service
public class AppointmentRuleService {

    public AppointmentRuleResponse findRule(String customerId) {
        String id = customerId == null ? "" : customerId.strip();

        if (id.isEmpty()) {
            return new AppointmentRuleResponse(
                    "INVALID_INPUT",
                    null,
                    null,
                    null,
                    null,
                    null,
                    "无已配置资料",
                    "请先提供企业客户编号。"
            );
        }

        if (!AppointmentBookingPolicy.CUSTOMER_ID.equals(id)) {
            return new AppointmentRuleResponse(
                    "NO_DATA",
                    id,
                    null,
                    null,
                    null,
                    null,
                    "无已配置资料",
                    "暂无该企业客户的预约规则，请核对客户编号。"
            );
        }

        return new AppointmentRuleResponse(
                "DEMO_DATA",
                id,
                "演示企业客户 DEMO001",
                AppointmentBookingPolicy.ADVANCE_DAYS,
                AppointmentBookingPolicy.RELEASE_TIME.toString(),
                AppointmentBookingPolicy.ZONE.getId(),
                "本地教学规则，非真实企业客户资料",
                "每个咨询日期提前"
                        + AppointmentBookingPolicy.ADVANCE_DAYS
                        + "天、墨尔本时间"
                        + AppointmentBookingPolicy.RELEASE_TIME
                        + "开放；开放后在预约日期范围内持续可约，满额除外。"
                        + "仅支持明天起的未来"
                        + AppointmentBookingPolicy.ADVANCE_DAYS
                        + "天，不支持当天预约。"
                        + "草稿不占名额，未开放确认可保留草稿等待；"
                        + "确认还需排班存在且名额充足。仅用于本地演示。"
        );
    }
}