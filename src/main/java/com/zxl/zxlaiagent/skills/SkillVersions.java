package com.zxl.zxlaiagent.skills;

import java.util.Map;

/** Explicit source-reviewed versions; registration never grants arbitrary tools or schemas. */
public final class SkillVersions {
    public record Policy(boolean formal, String draftSchema, boolean requiresSoftwareSymptom) {}
    private static final Map<String,Policy> REVIEWED=Map.of(
        "v1",new Policy(false,"ticket-draft-v1",false),
        "v2",new Policy(false,"ticket-draft-v2",false),
        "v3",new Policy(true,"ticket-draft-v1",false),
        "v4",new Policy(true,"ticket-draft-v2",false),
        "v5",new Policy(true,"ticket-draft-v2",true));
    private SkillVersions() {}
    public static Policy require(String version) {
        Policy policy=version==null?null:REVIEWED.get(version);
        if(policy==null)throw new IllegalArgumentException("SKILL_UNREVIEWED_VERSION");
        return policy;
    }
    public static String formalSchema(String version) {
        Policy policy=version==null?null:REVIEWED.get(version);
        return policy!=null&&policy.formal()?policy.draftSchema():"";
    }
    public static boolean formal(SkillDefinition definition) {
        return !formalSchema(definition.version()).isEmpty()
            && formalSchema(definition.version()).equals(definition.outputSchemaVersion())
            && definition.tools().equals(java.util.List.of(SkillDefinition.formalTool()));
    }
}
