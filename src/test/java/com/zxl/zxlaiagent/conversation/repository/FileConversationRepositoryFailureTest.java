package com.zxl.zxlaiagent.conversation.repository;

import com.fasterxml.jackson.databind.*;
import com.zxl.zxlaiagent.conversation.ConversationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FileConversationRepositoryFailureTest {
    @TempDir Path directory;
    private ObjectMapper mapper() { return new ObjectMapper().findAndRegisterModules(); }
    @Test void missingFileIsAbsentButMalformedJsonIsNotANewConversation() throws Exception {
        var repo = new FileConversationRepository(mapper(), directory.toString());
        var id = UUID.randomUUID();
        assertTrue(repo.find(id).isEmpty());
        byte[] broken = "{not-json".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var path = directory.resolve(id + ".json"); Files.write(path, broken);
        assertEquals("CONVERSATION_CORRUPT", assertThrows(ConversationException.class, () -> repo.find(id)).getCode());
        assertArrayEquals(broken, Files.readAllBytes(path));
    }
    @Test void validJsonWithDifferentIdIsRejectedWithoutRewritingIt() throws Exception {
        var json = mapper(); var repo = new FileConversationRepository(json, directory.toString());
        var original = repo.create("synthetic", "manus");
        var other = UUID.randomUUID(); var path = directory.resolve(other + ".json");
        byte[] content = json.writeValueAsBytes(original); Files.write(path, content);
        assertEquals("CONVERSATION_CORRUPT", assertThrows(ConversationException.class, () -> repo.find(other)).getCode());
        assertArrayEquals(content, Files.readAllBytes(path));
    }
    @Test void regularFileInsteadOfDirectoryProducesExplicitWriteFailure() throws Exception {
        // A deterministic filesystem obstacle, not a Windows ACL or disk-outage experiment.
        var obstacle = directory.resolve("regular-file"); Files.writeString(obstacle, "keep");
        var repo = new FileConversationRepository(mapper(), obstacle.toString());
        assertEquals("CONVERSATION_WRITE_FAILED", assertThrows(ConversationException.class,
            () -> repo.create("synthetic", "manus")).getCode());
        assertEquals("keep", Files.readString(obstacle));
    }
    @Test void injectedSerializationIoFailurePreservesPublishedBytesAndVersion() throws Exception {
        var normal = new FileConversationRepository(mapper(), directory.toString());
        var original = normal.create("synthetic", "manus");
        var path = directory.resolve(original.id() + ".json"); byte[] before = Files.readAllBytes(path);
        var json = spy(mapper()); var writer = mock(ObjectWriter.class);
        doReturn(writer).when(json).writerWithDefaultPrettyPrinter();
        when(writer.writeValueAsBytes(any())).thenThrow(new JsonMappingException((com.fasterxml.jackson.core.JsonParser)null,"synthetic serialization failure"));
        var failing = new FileConversationRepository(json, directory.toString());
        assertEquals("CONVERSATION_WRITE_FAILED", assertThrows(ConversationException.class,
            () -> failing.save(original.update("changed", original.messages(), original.runs()))).getCode());
        assertArrayEquals(before, Files.readAllBytes(path));
        assertEquals(original, normal.find(original.id()).orElseThrow());
        try (var paths = Files.list(directory)) { assertEquals(1, paths.count()); }
    }
}
