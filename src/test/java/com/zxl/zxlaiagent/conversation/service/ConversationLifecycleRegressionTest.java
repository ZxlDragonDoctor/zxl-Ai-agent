package com.zxl.zxlaiagent.conversation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zxl.zxlaiagent.agent.ToolCallAgent;
import com.zxl.zxlaiagent.agent.model.*;
import com.zxl.zxlaiagent.conversation.ConversationException;
import com.zxl.zxlaiagent.conversation.agent.*;
import com.zxl.zxlaiagent.conversation.repository.FileConversationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.messages.*;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class ConversationLifecycleRegressionTest {
    @TempDir Path directory;
    static class ControlledAgent extends ToolCallAgent {
        ControlledAgent() { super(new ToolCallback[0]); setSystemPrompt("synthetic"); setNextStepPrompt("next"); }
        @Override public SseEmitter runStream(String prompt) {
            getMessageList().add(new UserMessage(prompt)); return new SseEmitter();
        }
        AgentRunSnapshot finish() {
            getMessageList().add(new AssistantMessage("synthetic answer"));
            var snapshot = new AgentRunSnapshot(getMessageList(), AgentEndReason.ANSWER_READY, null);
            getCompletionListener().accept(snapshot); return snapshot;
        }
    }
    @Test void concurrentAdmissionBusyDeleteAndLateCompletionRespectConversationLeases() throws Exception {
        var repo = new FileConversationRepository(new ObjectMapper().findAndRegisterModules(), directory.toString());
        var guard = new ConversationRunGuard(); var created = new CopyOnWriteArrayList<ControlledAgent>();
        ConversationAgentProvider provider = new ConversationAgentProvider() {
            public AgentDefinition definition() { return new AgentDefinition("manus", "M", "M", "", ""); }
            public ToolCallAgent create() { var agent = new ControlledAgent(); created.add(agent); return agent; }
        };
        var registry = new ConversationAgentRegistry(List.of(provider));
        var conversations = new ConversationService(repo, guard, registry); var mapper = new ConversationMessageMapper();
        var service = new AgentConversationService(conversations, repo, guard, new ConversationContextWindow(mapper,8), mapper, registry);
        var a = conversations.create("A"); var b = conversations.create("B");
        var start = new CountDownLatch(1); var ready = new CountDownLatch(2); var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Object> submit = () -> { ready.countDown(); assertTrue(start.await(5,TimeUnit.SECONDS));
                try { return service.chat("question A", a.id().toString()); } catch (ConversationException failure) { return failure; } };
            var first = pool.submit(submit); var second = pool.submit(submit);
            assertTrue(ready.await(5,TimeUnit.SECONDS)); start.countDown();
            var results = List.of(first.get(10,TimeUnit.SECONDS),second.get(10,TimeUnit.SECONDS));
            assertEquals(1,results.stream().filter(SseEmitter.class::isInstance).count());
            var busy = results.stream().filter(ConversationException.class::isInstance).map(ConversationException.class::cast).findFirst().orElseThrow();
            assertEquals("CONVERSATION_BUSY",busy.getCode()); assertEquals(1,created.size());
            assertEquals(1,repo.find(a.id()).orElseThrow().runs().size());
            assertNotNull(service.chat("question B",b.id().toString()));
            assertTrue(guard.isBusy(a.id())); assertTrue(guard.isBusy(b.id())); assertEquals(2,created.size());
            var path = directory.resolve(a.id()+".json"); byte[] running = Files.readAllBytes(path);
            assertEquals("CONVERSATION_BUSY",assertThrows(ConversationException.class,()->conversations.delete(a.id())).getCode());
            assertArrayEquals(running,Files.readAllBytes(path));
            var oldAgent=created.get(0); var oldSnapshot=oldAgent.finish();
            var finished=repo.find(a.id()).orElseThrow();
            assertEquals("completed",finished.runs().get(0).status()); assertEquals(2,finished.messages().size());
            assertFalse(guard.isBusy(a.id())); assertTrue(guard.isBusy(b.id()));
            oldAgent.getCompletionListener().accept(oldSnapshot);
            assertEquals(finished,repo.find(a.id()).orElseThrow());
            assertNotNull(service.chat("new question A",a.id().toString()));
            var newer=repo.find(a.id()).orElseThrow();
            oldAgent.getCompletionListener().accept(new AgentRunSnapshot(oldSnapshot.messages(),AgentEndReason.MODEL_ERROR,"late synthetic failure"));
            assertEquals(newer,repo.find(a.id()).orElseThrow()); assertTrue(guard.isBusy(a.id())); assertTrue(guard.isBusy(b.id()));
            created.get(1).finish(); assertFalse(guard.isBusy(b.id())); assertTrue(guard.isBusy(a.id()));
            created.get(2).finish(); assertFalse(guard.isBusy(a.id()));
            assertEquals(2,repo.find(a.id()).orElseThrow().runs().size());
            assertEquals(4,repo.find(a.id()).orElseThrow().messages().size());
            conversations.delete(a.id()); assertTrue(repo.find(a.id()).isEmpty());
            assertTrue(repo.find(b.id()).isPresent());
        } finally { start.countDown(); pool.shutdownNow(); assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS)); }
    }
}
