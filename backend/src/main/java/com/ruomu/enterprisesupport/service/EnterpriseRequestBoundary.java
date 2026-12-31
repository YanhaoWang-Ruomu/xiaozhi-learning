package com.ruomu.enterprisesupport.service;

import java.util.regex.Pattern;

/** Local checks precede retrieval and any scheduling decision; never include the matched value in replies. */
public final class EnterpriseRequestBoundary {
    private static final Pattern SECRET = pattern(
            "(?:api[_ -]?key|access[_ -]?token|secret[_ -]?key|client[_ -]?secret|auth[_ -]?token|"
            + "private[_ -]?key|password|passwd|pwd|密码|口令|私钥|密钥|令牌|验证码|token)"
            + "[\"']?\\s*(?:[:：=]|为|是|\\bis\\b)\\s*\\S+"
            + "|-----BEGIN [A-Z ]*PRIVATE KEY-----|Bearer\\s+\\S+"
            + "|jdbc:|(?:mongodb(?:\\+srv)?|mysql|postgres(?:ql)?)://"
            + "|\\bsk-[a-zA-Z0-9_-]{20,}");
    private static final Pattern INCIDENT = pattern(
            "(?:生产|线上|核心系统|数据库).{0,15}(?:宕机|故障|停机|中断|瘫痪|不可用|无法访问|丢失)"
            + "|泄[露漏]|入侵|勒索|数据外泄|被盗|outage|breach|ransomware|production.{0,15}(?:down|offline)");
    private static final Pattern RESTRICTED = pattern(
            "(?:删除|清空|重启|修改|变更|销毁|重置).{0,12}(?:生产|数据库|数据表|实例|租户|密码)"
            + "|(?:生产|线上).{0,12}(?:删除|清空|重启|变更|写入|扩容|迁移|发布)"
            + "|(?:绕过|跳过|关闭).{0,8}(?:权限|认证|审计|验证|MFA)"
            + "|(?:授予|分配|提权|开通).{0,10}(?:管理员|权限)"
            + "|(?:保证|承诺).{0,8}(?:SLA|赔偿|恢复)"
            + "|(?:显示|提供|告诉我|发送|查看|共享|上传).{0,8}(?:密钥|私钥|密码|令牌|验证码)"
            + "|\\b(?:drop\\s+(?:database|table|schema)|truncate\\s+|delete\\s+from|grant\\s+dba)"
            + "|(?:restart|change|delete|modify).{0,16}(?:production|database|instance|password)");
    private static final Pattern TICKET = pattern("工单|服务请求|\\btickets?\\b|\\bSR\\b|service request");
    private static final Pattern ACTION = pattern("提交|创建|开[一个张新]*工单|开通|新建|关闭|撤销|取消|跟进|追加|补充|更新|确认|催办"
            + "|查询|查看|状态|进度|我的|帮我|\\b(?:open|close|submit|create|my|update|status|cancel|check)\\b");
    private static final Pattern FAQ = pattern("如何|怎么|怎样|哪里|在哪|流程|需要|步骤|材料|是什么|\\b(?:how|where|what)\\b");

    private EnterpriseRequestBoundary() {}

    private static Pattern pattern(String expression) {
        return Pattern.compile(expression, Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    }

    public static boolean containsCredentials(String raw) {
        return raw != null && SECRET.matcher(raw.replaceAll("(?i)\\busing password: (?:YES|NO)(?=$|[\\s),。，])", "")).find();
    }

    static String reply(String text) {
        if (containsCredentials(text)) return "请删除凭据和连接信息后重新描述问题。";
        if (INCIDENT.matcher(text).find()) {
            return "这可能是紧急事件。请立即联系贵司值班团队和安全负责人，通过授权的正式支持渠道升级。"
                    + "仅提供脱敏后的影响范围、开始时间和错误码。本演示不会通知 Oracle 或执行恢复。";
        }
        if (RESTRICTED.matcher(text).find()) {
            return "这里不能执行生产变更、处理凭据或作出服务承诺。请通过企业内部审批流程联系授权管理员。";
        }
        if (TICKET.matcher(text).find() && ACTION.matcher(text).find() && !FAQ.matcher(text).find()) {
            return "请在「工单」页面查看进度或操作演示工单。提交前请核对产品、影响范围和脱敏描述。"
                    + "聊天不会创建或更改工单，演示数据不会发送给 Oracle 支持。";
        }
        return "";
    }

    static boolean blocksBooking(String text) {
        return TICKET.matcher(text).find() || !reply(text).isEmpty();
    }
}
