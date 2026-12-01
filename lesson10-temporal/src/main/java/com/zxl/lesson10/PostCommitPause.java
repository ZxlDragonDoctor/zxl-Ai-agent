package com.zxl.lesson10;

import java.nio.file.*;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Explicit local fault injection only. Defaults to no hook; never changes operationId, deadline or business receipt. */
final class PostCommitPause {
    private PostCommitPause() {}
    static Consumer<Receipt> fromEnvironment(Map<String,String> env,Path allowedRoot) {
        if(!"true".equals(env.get("LESSON10_PAUSE_AFTER_COMMIT")))return receipt -> {};
        String value=env.get("LESSON10_POST_COMMIT_MARKER");
        if(value==null||value.isBlank())throw new IllegalArgumentException("Explicit lab marker required");
        Path root=allowedRoot.toAbsolutePath().normalize(),marker=Path.of(value).toAbsolutePath().normalize();
        if(!marker.startsWith(root)||marker.equals(root)||Files.exists(marker)||!Files.isDirectory(marker.getParent()))throw new IllegalArgumentException("New marker within lesson target required");
        try{if(!marker.getParent().toRealPath().startsWith(root.toRealPath()))throw new IllegalArgumentException("Marker links outside target forbidden");}catch(java.io.IOException e){throw new IllegalArgumentException("Marker parent unavailable");}
        return receipt -> {
            if(!receipt.operationId().matches("postcommit-[a-f0-9-]{36}")||!receipt.ticketId().matches("[a-f0-9-]{36}"))throw new IllegalArgumentException("Synthetic lab receipt required");
            try {
                String json="{\"operationId\":\""+receipt.operationId()+"\",\"ticketId\":\""+receipt.ticketId()+"\"}";
                Path staged=Files.createTempFile(marker.getParent(),"postcommit-",".pending");
                // Publish complete bytes exclusively; ATOMIC_MOVE may replace an existing target on some platforms.
                try{Files.writeString(staged,json);Files.createLink(marker,staged);}finally{Files.deleteIfExists(staged);}
                if(!new CountDownLatch(1).await(60,TimeUnit.SECONDS))throw new IllegalStateException("POST_COMMIT_PAUSE_TIMEOUT");
            }catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException("POST_COMMIT_PAUSE_INTERRUPTED");}
            catch(java.io.IOException unavailable){throw new IllegalStateException("POST_COMMIT_MARKER_UNAVAILABLE");}
        };
    }
}
