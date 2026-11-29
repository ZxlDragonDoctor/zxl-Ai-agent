package com.zxl.zxlaiagent.skills;

import java.util.regex.Pattern;

/** Minimum deterministic intake fields before knowledge lookup. */
final class SkillInput {
    private static final Pattern SOFTWARE = Pattern.compile(
            "(?i)vpn|sso|邮箱|email|mail|网络|network|客户端|client|登录|login|权限|permission|office|打印|printer");
    private static final Pattern CODE = Pattern.compile(
            "(?i)(?<![a-z0-9])[a-z]{0,8}[-_ ]?\\d{2,6}(?![a-z0-9])");
    private static final Pattern HARDWARE = Pattern.compile(
            "(?i)\\b(keyboard|projector|chair|badge|printer)\\b|键盘|投影仪|办公椅|门禁卡|打印机");
    private static final Pattern SYMPTOM = Pattern.compile(
            "(?i)\\b(broken|damaged|missing|lost|repair|unresponsive)\\b|does(?:n't| not) work|"
                    + "won't (?:start|print|respond)|损坏|坏了|丢失|无法(?:开机|打印|使用)|不响应|维修|修理");
    private static final Pattern SOFTWARE_SYMPTOM = Pattern.compile(
            "(?i)\\b(failed|failing|blocked|locked|denied|timeout|unavailable|crash(?:ed|es)?)\\b|"
            + "timed out|cannot (?:log ?in|connect|access)|unable to (?:log ?in|connect|access)|"
            + "失败|无法(?:登录|登陆|连接|访问)|锁定|被锁|拒绝|超时|崩溃|不可用");
    static final String CLARIFICATION =
            "请补充产品、错误码及现象，或设备名称和具体故障。 / Provide product and error code, or device and a concrete fault.";

    private SkillInput() {}

    static String clarification(String version) {
        return SkillVersions.require(version).requiresSoftwareSymptom()
                ? "请补充产品、错误码及具体故障现象，或设备名称和具体故障。 / Provide product, error code, and a concrete symptom, or device and a concrete fault."
                : CLARIFICATION;
    }

    static boolean ready(String question, String version) {
        boolean strict=SkillVersions.require(version).requiresSoftwareSymptom();
        if(!strict)return ready(question);
        if(question==null)return false;
        return (SOFTWARE.matcher(question).find() && CODE.matcher(question).find() && SOFTWARE_SYMPTOM.matcher(question).find())
                || (HARDWARE.matcher(question).find() && SYMPTOM.matcher(question).find());
    }

    static boolean ready(String question) {
        if (question == null) return false;
        return (SOFTWARE.matcher(question).find() && CODE.matcher(question).find())
                || (HARDWARE.matcher(question).find() && SYMPTOM.matcher(question).find());
    }
}
