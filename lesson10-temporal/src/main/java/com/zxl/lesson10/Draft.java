package com.zxl.lesson10;

public record Draft(String operationId, String title, String description, int version) {
    public Draft {
        Request checked = new Request(operationId,title,description,0,version);
        operationId=checked.operationId(); title=checked.title(); description=checked.description();
    }
    public String fingerprint() {
        String canonical="ticket-v1:"+title.length()+":"+title+description.length()+":"+description;
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch(java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
}
