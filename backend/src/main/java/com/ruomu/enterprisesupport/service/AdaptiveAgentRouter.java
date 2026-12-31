package com.ruomu.enterprisesupport.service;

import java.util.List;

/** Bounded server routing, not an autonomous planner. Raw current-turn input only. */
public final class AdaptiveAgentRouter {
    public enum Route { DIRECT, KNOWLEDGE, BOOKING, CLARIFY, GENERAL }
    public record Decision(Route route,String reason,List<String> steps,String reply) {
        public boolean retrieve(){return route==Route.KNOWLEDGE||route==Route.GENERAL;}
    }
    private AdaptiveAgentRouter(){}
    public static Decision decide(String raw,BookingTurn booking) {
        String q=raw==null?"":raw.strip();
        if(q.isBlank())return new Decision(Route.CLARIFY,"EMPTY",List.of("clarify"),"请说明想了解的事项。");
        String boundary=EnterpriseRequestBoundary.reply(q);
        if(!boundary.isBlank())
            return new Decision(Route.DIRECT,"SUPPORT_BOUNDARY",List.of("local_guidance"),boundary);
        if(booking!=null&&booking.handled()){
            boolean ambiguous=booking.dateConflict()||booking.uncertain()||booking.customer()==null||booking.service()==null;
            return new Decision(ambiguous?Route.CLARIFY:Route.BOOKING,ambiguous?"BOOKING_NEEDS_DETAIL":"VERIFIED_BOOKING",
                    ambiguous?List.of("clarify"):booking.draft()?List.of("query_sessions","validate_selection","prepare_draft","human_confirmation"):List.of("query_sessions","answer_from_result"),"");
        }
        if(q.matches("(?i)(你好|您好|嗨|hello|hi|谢谢|谢谢你|再见)[！!。.\\s]*"))
            return new Decision(Route.DIRECT,"EXACT_GREETING",List.of("direct"),"你好，我是企业支持助手，可以查询 Oracle 产品资料、介绍工单流程，或帮你预约 OCI 技术咨询。");
        if(q.matches("(这个|那个|怎么办|在哪里|多少钱|什么时候)[？?。\\s]*"))
            return new Decision(Route.CLARIFY,"NO_REFERENT",List.of("clarify"),"请说明产品名称、遇到的问题和脱敏后的错误码。");
        if(isKnowledgeQuery(q))
            return new Decision(Route.KNOWLEDGE,"ENTERPRISE_SUPPORT",List.of("retrieve","check_evidence","answer_or_clarify"),"");
        return new Decision(Route.GENERAL,"UNCLASSIFIED",List.of("existing_retrieval","existing_model"),"");
    }

    static boolean isKnowledgeQuery(String query) {
        return query.matches("(?is).*(Oracle|OCI|云|数据库|MySQL|Fusion|IAM|MFA|租户|账单|技术|"
                + "工单|支持|企业客户|服务台|客服|咨询|预约|费用|配额|材料|服务请求|ticket|support|billing|database|service request).*");
    }
}
