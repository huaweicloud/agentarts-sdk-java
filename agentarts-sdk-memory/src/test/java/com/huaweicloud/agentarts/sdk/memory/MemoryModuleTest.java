package com.huaweicloud.agentarts.sdk.memory;

import com.huaweicloud.agentarts.sdk.memory.model.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import java.lang.reflect.Method;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Tests for Memory module: model classes, MemoryClient API parity, MemorySession, RetrievalConfig.
 */
class MemoryModuleTest {

    @Nested
    @DisplayName("AsyncMemorySession")
    class AsyncMemorySessionTests {

        @Test
        void sharesLazyInitializationAcrossSubscribers() {
            MemoryClient client = mock(MemoryClient.class);
            when(client.getRegionName()).thenReturn("test-region");
            SessionInfo created = new SessionInfo();
            created.setId("session-id");
            when(client.createMemorySessionAsync("space-id", null, "actor-id", null))
                    .thenReturn(Mono.just(created));
            AsyncMemorySession session =
                    new AsyncMemorySession(client, "space-id", "actor-id", null);

            session.initialize().block();
            session.initialize().block();

            assertEquals("session-id", session.getSessionId());
            verify(client, times(1))
                    .createMemorySessionAsync("space-id", null, "actor-id", null);
        }

        @Test
        void retriesInitializationAfterFailure() {
            MemoryClient client = mock(MemoryClient.class);
            when(client.getRegionName()).thenReturn("test-region");
            SessionInfo created = new SessionInfo();
            created.setId("session-id");
            when(client.createMemorySessionAsync("space-id", null, "actor-id", null))
                    .thenReturn(Mono.error(new IllegalStateException("temporary failure")))
                    .thenReturn(Mono.just(created));
            AsyncMemorySession session =
                    new AsyncMemorySession(client, "space-id", "actor-id", null);

            assertThrows(IllegalStateException.class, () -> session.initialize().block());
            session.initialize().block();

            assertEquals("session-id", session.getSessionId());
            verify(client, times(2))
                    .createMemorySessionAsync("space-id", null, "actor-id", null);
        }

        @Test
        void delegatesOperationsAndDoesNotCloseInjectedClient() {
            MemoryClient client = mock(MemoryClient.class);
            when(client.getRegionName()).thenReturn("test-region");
            MemoryInfo memory = mock(MemoryInfo.class);
            when(client.getMemoryAsync("space-id", "memory-id")).thenReturn(Mono.just(memory));
            AsyncMemorySession session =
                    new AsyncMemorySession(client, "space-id", "actor-id", "session-id");

            assertSame(memory, session.getMemory("memory-id").block());
            session.closeAsync().block();

            verify(client).getMemoryAsync("space-id", "memory-id");
            verify(client, never()).close();
            assertThrows(IllegalStateException.class, () -> session.initialize().block());
        }
    }

    // ========================
    // API verification: Method signature verification
    // ========================

    @Nested
    @DisplayName("API method verification: MemoryClient")
    class PythonParityTests {

        @Test
        void controlPlaneMethodsExist() throws Exception {
            // MemoryClient control plane methods
            Class<?> cls = MemoryClient.class;
            assertNotNull(cls.getMethod("createSpace", String.class, int.class, String.class));
            assertNotNull(cls.getMethod("createSpace", String.class));
            assertNotNull(cls.getMethod("getSpace", String.class));
            assertNotNull(cls.getMethod("listSpaces", int.class, int.class));
            assertNotNull(cls.getMethod("listSpaces"));
            assertNotNull(cls.getMethod("updateSpace", String.class, String.class, String.class, Integer.class));
            assertNotNull(cls.getMethod("deleteSpace", String.class));
            assertNotNull(cls.getMethod("createApiKey"));
        }

        @Test
        void dataPlaneMethodsExist() throws Exception {
            // MemoryClient data plane methods
            Class<?> cls = MemoryClient.class;
            assertNotNull(cls.getMethod("createMemorySession", String.class, String.class, String.class, String.class));
            assertNotNull(cls.getMethod("createMemorySession", String.class, String.class, String.class, String.class, Map.class, Boolean.class, Map.class));
            assertNotNull(cls.getMethod("createMemorySession", String.class));
            assertNotNull(cls.getMethod("listMemorySessions", String.class, int.class, int.class, SessionListFilter.class));
            assertNotNull(cls.getMethod("listMemorySessions", String.class));
            assertNotNull(cls.getMethod("getMemorySession", String.class, String.class));
            assertNotNull(cls.getMethod("deleteMemorySession", String.class, String.class));
            assertNotNull(cls.getMethod("addMessages", String.class, String.class, List.class));
            assertNotNull(cls.getMethod("addMessages", String.class, String.class, List.class, Long.class, String.class, boolean.class));
            assertNotNull(cls.getMethod("addMessages", String.class, String.class, List.class, Long.class, String.class, boolean.class, String.class));
            assertNotNull(cls.getMethod("getLastKMessages", String.class, int.class, String.class));
            assertNotNull(cls.getMethod("getMessage", String.class, String.class, String.class));
            assertNotNull(cls.getMethod("listMessages", String.class, String.class, int.class, int.class));
            assertNotNull(cls.getMethod("listMessages", String.class, String.class, int.class, int.class, MessageListFilter.class));
            assertNotNull(cls.getMethod("listMessages", String.class));
            assertNotNull(cls.getMethod("searchMemories", String.class, MemorySearchFilter.class));
            assertNotNull(cls.getMethod("searchMemories", String.class));
            assertNotNull(cls.getMethod("listMemories", String.class, int.class, int.class, MemoryListFilter.class));
            assertNotNull(cls.getMethod("listMemories", String.class));
            assertNotNull(cls.getMethod("getMemory", String.class, String.class));
            assertNotNull(cls.getMethod("deleteMemory", String.class, String.class));
            assertNotNull(cls.getMethod("createMemory", String.class, CreateMemoryRequest.class));
            assertNotNull(cls.getMethod("updateMemory", String.class, String.class, UpdateMemoryRequest.class));
            assertNotNull(cls.getMethod("createProfileMem", String.class, CreateProfileMemRequest.class));
            assertNotNull(cls.getMethod("listProfileMems", String.class, int.class, int.class, ProfileMemListFilter.class));
            assertNotNull(cls.getMethod("listProfileMems", String.class));
            assertNotNull(cls.getMethod("getProfileMem", String.class, String.class));
            assertNotNull(cls.getMethod("updateProfileMem", String.class, String.class, UpdateProfileMemRequest.class));
            assertNotNull(cls.getMethod("deleteProfileMem", String.class, String.class));
            assertNotNull(cls.getMethod("createProfileTemplate", String.class, CreateProfileTemplateRequest.class));
            assertNotNull(cls.getMethod("listProfileTemplates", String.class, int.class, int.class, ProfileTemplateListFilter.class));
            assertNotNull(cls.getMethod("listProfileTemplates", String.class));
            assertNotNull(cls.getMethod("getProfileTemplate", String.class, String.class));
            assertNotNull(cls.getMethod("updateProfileTemplate", String.class, String.class, UpdateProfileTemplateRequest.class));
            assertNotNull(cls.getMethod("deleteProfileTemplate", String.class, String.class));
        }

        @Test
        void dataPlaneAsyncMethodsExist() throws Exception {
            Class<?> cls = MemoryClient.class;
            assertNotNull(cls.getMethod("listMemorySessionsAsync", String.class, int.class, int.class, SessionListFilter.class));
            assertNotNull(cls.getMethod("getMemorySessionAsync", String.class, String.class));
            assertNotNull(cls.getMethod("deleteMemorySessionAsync", String.class, String.class));
            assertNotNull(cls.getMethod("addMessagesAsync", String.class, String.class, List.class, Long.class, String.class, boolean.class, String.class));
            assertNotNull(cls.getMethod("listMessagesAsync", String.class, String.class, int.class, int.class, MessageListFilter.class));
            assertNotNull(cls.getMethod("createMemoryAsync", String.class, CreateMemoryRequest.class));
            assertNotNull(cls.getMethod("updateMemoryAsync", String.class, String.class, UpdateMemoryRequest.class));
            assertNotNull(cls.getMethod("createProfileMemAsync", String.class, CreateProfileMemRequest.class));
            assertNotNull(cls.getMethod("listProfileMemsAsync", String.class, int.class, int.class, ProfileMemListFilter.class));
            assertNotNull(cls.getMethod("getProfileMemAsync", String.class, String.class));
            assertNotNull(cls.getMethod("updateProfileMemAsync", String.class, String.class, UpdateProfileMemRequest.class));
            assertNotNull(cls.getMethod("deleteProfileMemAsync", String.class, String.class));
            assertNotNull(cls.getMethod("createProfileTemplateAsync", String.class, CreateProfileTemplateRequest.class));
            assertNotNull(cls.getMethod("listProfileTemplatesAsync", String.class, int.class, int.class, ProfileTemplateListFilter.class));
            assertNotNull(cls.getMethod("getProfileTemplateAsync", String.class, String.class));
            assertNotNull(cls.getMethod("updateProfileTemplateAsync", String.class, String.class, UpdateProfileTemplateRequest.class));
            assertNotNull(cls.getMethod("deleteProfileTemplateAsync", String.class, String.class));
        }

        @Test
        void constructorMatchesPython() throws Exception {
            // Expected: constructors(regionName, apiKey, verifySsl), (regionName, apiKey), ()
            Class<?> cls = MemoryClient.class;
            assertNotNull(cls.getConstructor(String.class, String.class, boolean.class));
            assertNotNull(cls.getConstructor(String.class, String.class));
            assertNotNull(cls.getConstructor());
        }

        @Test
        void implementsAutoCloseable() {
            // Expected: implements AutoCloseable
            assertTrue(AutoCloseable.class.isAssignableFrom(MemoryClient.class));
        }
    }

    // ========================
    // Model classes
    // ========================

    @Nested
    @DisplayName("Model classes")
    class ModelTests {

        @Test
        void textMessageToDict() {
            TextMessage msg = new TextMessage("user", "Hello!");
            Map<String, Object> dict = msg.toDict();
            // Expected: {role, parts:[{type:"text", text:content}]}
            assertEquals("user", dict.get("role"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> parts = (List<Map<String, Object>>) dict.get("parts");
            assertEquals(1, parts.size());
            assertEquals("text", parts.get(0).get("type"));
            assertEquals("Hello!", parts.get(0).get("text"));
        }

        @Test
        void textMessageEmptyContentThrows() {
            TextMessage msg = new TextMessage("user", "");
            assertThrows(IllegalArgumentException.class, msg::toDict);
        }

        @Test
        void textMessageWithMeta() {
            TextMessage msg = new TextMessage("assistant", "Hi");
            msg.setMeta("some-meta");
            Map<String, Object> dict = msg.toDict();
            assertEquals("some-meta", dict.get("meta"));
        }

        @Test
        void toolCallMessageToDict() {
            ToolCallMessage msg = new ToolCallMessage("call-1", "search", Map.of("query", "test"));
            Map<String, Object> dict = msg.toDict();
            // Expected: OpenAPI parts format for tool_call
            assertEquals("tool", dict.get("role"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> parts = (List<Map<String, Object>>) dict.get("parts");
            assertEquals(1, parts.size());
            assertEquals("tool_call", parts.get(0).get("type"));
            @SuppressWarnings("unchecked")
            Map<String, Object> toolCall = (Map<String, Object>) parts.get(0).get("tool_call");
            assertEquals("call-1", toolCall.get("id"));
            assertEquals("search", toolCall.get("name"));
            assertTrue(toolCall.get("arguments").toString().contains("query"));
        }

        @Test
        void toolCallMessageStringArgs() {
            ToolCallMessage msg = new ToolCallMessage("call-2", "exec", "{\"code\":\"print(1)\"}");
            assertEquals("{\"code\":\"print(1)\"}", msg.getArguments());
        }

        @Test
        void toolResultMessageToDict() {
            ToolResultMessage msg = new ToolResultMessage("call-1", "result data");
            Map<String, Object> dict = msg.toDict();
            // Expected: OpenAPI parts format for tool_result
            assertEquals("tool", dict.get("role"));
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> parts = (List<Map<String, Object>>) dict.get("parts");
            assertEquals(1, parts.size());
            assertEquals("tool_result", parts.get(0).get("type"));
            @SuppressWarnings("unchecked")
            Map<String, Object> toolResult = (Map<String, Object>) parts.get(0).get("tool_result");
            assertEquals("call-1", toolResult.get("tool_call_id"));
            assertEquals("result data", toolResult.get("content"));
        }

        @Test
        void toolResultMessageWithAssetRef() {
            ToolResultMessage msg = new ToolResultMessage("call-1", "data");
            msg.setAssetRef(Map.of("file_id", "f-123"));
            Map<String, Object> dict = msg.toDict();
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> parts = (List<Map<String, Object>>) dict.get("parts");
            @SuppressWarnings("unchecked")
            Map<String, Object> toolResult = (Map<String, Object>) parts.get(0).get("tool_result");
            assertNotNull(toolResult.get("asset_ref"));
        }

        @Test
        void memorySearchFilterToDict() {
            MemorySearchFilter filter = new MemorySearchFilter();
            filter.setQuery("test query");
            filter.setActorId("actor-1");
            filter.setTopK(5);
            filter.setMinScore(0.7);
            Map<String, Object> dict = filter.toDict();
            assertEquals("test query", dict.get("query"));
            assertEquals("actor-1", dict.get("actor_id"));
            assertEquals(5, dict.get("top_k"));
            assertEquals(0.7, dict.get("min_score"));
        }

        @Test
        void memorySearchFilterExcludesNulls() {
            MemorySearchFilter filter = new MemorySearchFilter();
            filter.setQuery("test");
            Map<String, Object> dict = filter.toDict();
            assertTrue(dict.containsKey("query"));
            assertFalse(dict.containsKey("actor_id"));
            assertFalse(dict.containsKey("top_k"));
        }

        @Test
        void memoryListFilterToDict() {
            MemoryListFilter filter = new MemoryListFilter();
            filter.setActorId("actor-1");
            filter.setSortBy("created_at");
            filter.setSortOrder("desc");
            Map<String, Object> dict = filter.toDict();
            assertEquals("actor-1", dict.get("actor_id"));
            assertEquals("created_at", dict.get("sort_by"));
            assertEquals("desc", dict.get("sort_order"));
        }
    }

    // ========================
    // RetrievalConfig field verification
    // ========================

    @Nested
    @DisplayName("RetrievalConfig field verification")
    class RetrievalConfigTests {

        @Test
        void defaultValuesMatchPython() {
            // Python: user_id=None, max_tokens=0, top_k=2, score_threshold=0.6
            RetrievalConfig config = new RetrievalConfig();
            assertNull(config.getUserId());
            assertEquals(0, config.getMaxTokens());
            assertEquals(2, config.getTopK());
            assertEquals(0.6, config.getScoreThreshold(), 0.001);
        }

        @Test
        void fieldsSettable() {
            RetrievalConfig config = new RetrievalConfig();
            config.setUserId("user-1");
            config.setMaxTokens(100);
            config.setTopK(5);
            config.setScoreThreshold(0.8);
            assertEquals("user-1", config.getUserId());
            assertEquals(100, config.getMaxTokens());
            assertEquals(5, config.getTopK());
            assertEquals(0.8, config.getScoreThreshold(), 0.001);
        }
    }

    // ========================
    // MemorySession wrapper verification
    // ========================

    @Nested
    @DisplayName("MemorySession wrapper verification")
    class SessionTests {

        @Test
        void factoryMethodExists() throws Exception {
            // Python: MemorySession.of(space_id, actor_id, session_id=None, region_name=None, api_key=None)
            assertNotNull(MemorySession.class.getMethod("of", String.class, String.class, String.class, String.class, String.class));
            assertNotNull(MemorySession.class.getMethod("of", String.class, String.class));
        }

        @Test
        void preBoundMethodsExist() throws Exception {
            // Python: MemorySession pre-binds space_id/session_id
            Class<?> cls = MemorySession.class;
            assertNotNull(cls.getMethod("addMessages", List.class));
            assertNotNull(cls.getMethod("getLastKMessages", int.class));
            assertNotNull(cls.getMethod("getMessage", String.class));
            assertNotNull(cls.getMethod("listMessages"));
            assertNotNull(cls.getMethod("searchMemories"));
            assertNotNull(cls.getMethod("listMemories"));
            assertNotNull(cls.getMethod("getMemory", String.class));
            assertNotNull(cls.getMethod("deleteMemory", String.class));
        }

        @Test
        void implementsAutoCloseable() {
            assertTrue(AutoCloseable.class.isAssignableFrom(MemorySession.class));
        }
    }
}
