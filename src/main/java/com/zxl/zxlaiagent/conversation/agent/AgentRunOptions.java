package com.zxl.zxlaiagent.conversation.agent;

/** Business selection only. Identity, endpoints and tool permissions never come from this request. */
public record AgentRunOptions(String skillId, String skillVersion, com.zxl.zxlaiagent.artifact.answer.FileArtifactInput fileInput) {
    public AgentRunOptions(String skillId,String skillVersion){this(skillId,skillVersion,null);}
    public static final AgentRunOptions NONE = new AgentRunOptions(null, null);
    public AgentRunOptions {
        if(fileInput!=null&&(skillId!=null||skillVersion!=null))throw new IllegalArgumentException("INCOMPATIBLE_AGENT_OPTIONS");
        if (skillId != null && !skillId.matches("[a-z][a-z0-9-]{1,63}"))
            throw new IllegalArgumentException("INVALID_SKILL_SELECTION");
        if (skillVersion != null && !skillVersion.matches("v[1-9][0-9]{0,3}"))
            throw new IllegalArgumentException("INVALID_SKILL_VERSION");
        if (skillVersion != null && skillId == null)
            throw new IllegalArgumentException("SKILL_ID_REQUIRED");
    }
    public boolean isEmpty() { return skillId == null && skillVersion == null && fileInput == null; }
    @Override public String toString(){return "AgentRunOptions[skillId="+skillId+",skillVersion="+skillVersion+",fileInput="+(fileInput==null?"none":"REDACTED")+"]";}
}
