package com.zxl.zxlaiagent.skills;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SkillInputTest {
    @Test void hardwareNeedsAnIdentifiedDeviceAndConcreteSymptom() {
        for (String question : new String[]{"Draft a ticket for a broken keyboard.",
                "Repair the conference projector.", "My office chair is damaged.",
                "I lost my access badge.", "The printer does not work.", "键盘损坏，需要更换",
                "投影仪无法开机", "办公椅坏了", "门禁卡丢失", "打印机无法打印"}) {
            assertTrue(SkillInput.ready(question), question);
        }
        for (String question : new String[]{"keyboard", "Tell me about the printer", "Something is broken",
                "VPN login failed", "The keyboard is working", "office chair"}) {
            assertFalse(SkillInput.ready(question), question);
        }
    }

    @Test void preservesSoftwareErrorCodeMinimum() {
        assertTrue(SkillInput.ready("VPN 401 access failed"));
        assertTrue(SkillInput.ready("SSO 403 无法登录"));
        assertFalse(SkillInput.ready("error 401"));
        assertFalse(SkillInput.ready("VPN"));
    }
    @Test void v5StrictIntakePreservesOlderVersionsAndHardware() {
        for(String version:new String[]{"v3","v4"})assertTrue(SkillInput.ready("SSO-401",version));
        for(String question:new String[]{"SSO-401","SSO 无法登录","401 failed","SSO-401 how to handle"})
            assertFalse(SkillInput.ready(question,"v5"),question);
        for(String question:new String[]{"SSO-401 无法登录","SSO-401 login failed","VPN 401 cannot connect","打印机无法打印"})
            assertTrue(SkillInput.ready(question,"v5"),question);
        assertThrows(IllegalArgumentException.class,()->SkillInput.ready("SSO-401 failed","v99"));
    }
    @Test void clarificationUsesCapturedVersionAndPreservesLegacyText() {
        assertEquals(SkillInput.CLARIFICATION,SkillInput.clarification("v3"));
        assertEquals(SkillInput.CLARIFICATION,SkillInput.clarification("v4"));
        assertTrue(SkillInput.clarification("v5").contains("product, error code, and a concrete symptom"));
        assertThrows(IllegalArgumentException.class,()->SkillInput.clarification("v99"));
    }
}
