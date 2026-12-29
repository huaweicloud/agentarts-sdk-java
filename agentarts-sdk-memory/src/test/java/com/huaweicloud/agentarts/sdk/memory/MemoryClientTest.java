package com.huaweicloud.agentarts.sdk.memory;

import com.huaweicloud.agentarts.sdk.core.APIException;
import com.huaweicloud.agentarts.sdk.core.util.JsonUtils;
import com.huaweicloud.agentarts.sdk.memory.model.*;
import com.huaweicloud.agentarts.sdk.service.http.BaseHttpClient;
import com.huaweicloud.agentarts.sdk.service.http.RequestResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MemoryClientTest {

    private BaseHttpClient controlPlane;
    private BaseHttpClient dataPlane;
    private MemoryClient client;

    @BeforeEach
    void setUp() {
        controlPlane = mock(BaseHttpClient.class);
        dataPlane = mock(BaseHttpClient.class);
        client = new MemoryClient("test-region", "key", true, controlPlane, dataPlane);
    }

    @Test
    void executesControlPlaneOperationsAndParsesResponses() throws Exception {
        when(controlPlane.request(eq("GET"), eq("/spaces"), isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success("{\"spaces\":[],\"total\":0,\"size\":20,\"offset\":0}")));
        when(controlPlane.post(eq("/space-keys"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"key-id\",\"api_key\":\"key\"}")));
        when(controlPlane.put(eq("/spaces/space"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"space\",\"name\":\"updated\"}")));

        var spaces = client.listSpaces();
        assertNotNull(spaces);
        assertEquals(0, spaces.getTotal());
        assertEquals("key-id", client.createApiKey().getId());
        assertEquals("updated", client.updateSpace("space", "updated", null, null).getName());
        assertEquals("test-region", client.getRegionName());
    }

    @Test
    void encodesUntrustedIdentifiersAsPathSegments() throws Exception {
        when(dataPlane.get("/spaces/..%2Fspace/memories/memory%3Fx%3D1"))
                .thenReturn(Mono.just(success("{\"id\":\"memory\"}")));

        assertEquals("memory", client.getMemory("../space", "memory?x=1").getId());
        verify(dataPlane).get("/spaces/..%2Fspace/memories/memory%3Fx%3D1");
        assertThrows(IllegalArgumentException.class, () -> client.getSpace(" "));
    }

    @Test
    void sendsCompleteCreateSpaceConfiguration() throws Exception {
        when(controlPlane.post(eq("/space-keys"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"generated-id\",\"api_key\":\"generated-value\"}")));
        when(controlPlane.post(eq("/spaces"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"space-id\"}")));

        var created = client.createSpace(
                "production-space",
                336,
                "production configuration",
                List.of(Map.of("key", "environment", "value", "production")),
                60,
                4000,
                100,
                false,
                "vpc-id",
                "subnet-id",
                List.of("semantic"),
                List.of(Map.of("name", "custom")));

        ArgumentCaptor<CreateSpaceRequest> request = ArgumentCaptor.forClass(CreateSpaceRequest.class);
        verify(controlPlane).post(eq("/spaces"), isNull(), request.capture());
        CreateSpaceRequest body = request.getValue();
        assertEquals("space-id", created.getId());
        assertEquals("generated-value", created.getApiKey());
        assertEquals("generated-id", created.getApiKeyId());
        assertEquals("generated-id", body.getApiKeyId());
        assertEquals(60, body.getMemoryExtractIdleSeconds());
        assertEquals(List.of("semantic"), body.getMemoryStrategiesBuiltin());
        assertEquals(false, body.getNetworkAccess().get("public_access_enable"));
        @SuppressWarnings("unchecked")
        Map<String, Object> privateAccess =
                (Map<String, Object>) body.getNetworkAccess().get("private_access_config");
        assertEquals("vpc-id", privateAccess.get("vpc_id"));
        assertEquals("subnet-id", privateAccess.get("subnet_id"));
    }

    @Test
    void basicCreateSpaceUsesPythonDefaults() throws Exception {
        when(controlPlane.post(eq("/space-keys"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"generated-id\"}")));
        when(controlPlane.post(eq("/spaces"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"space-id\"}")));

        client.createSpace("basic-space");

        ArgumentCaptor<CreateSpaceRequest> request = ArgumentCaptor.forClass(CreateSpaceRequest.class);
        verify(controlPlane).post(eq("/spaces"), isNull(), request.capture());
        assertNull(request.getValue().getMemoryStrategiesBuiltin());
        assertEquals(true, request.getValue().getNetworkAccess().get("public_access_enable"));
    }

    @Test
    void sendsCompleteUpdateSpaceConfiguration() throws Exception {
        when(controlPlane.put(eq("/spaces/space-id"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"space-id\"}")));

        client.updateSpace(
                "space-id",
                "renamed",
                "updated",
                336,
                true,
                60,
                4000,
                100,
                List.of(Map.of("key", "environment", "value", "production")),
                List.of("semantic"));

        ArgumentCaptor<UpdateSpaceRequest> request = ArgumentCaptor.forClass(UpdateSpaceRequest.class);
        verify(controlPlane).put(eq("/spaces/space-id"), isNull(), request.capture());
        UpdateSpaceRequest body = request.getValue();
        assertTrue(body.getMemoryExtractEnabled());
        assertEquals(60, body.getMemoryExtractIdleSeconds());
        assertEquals(4000, body.getMemoryExtractMaxTokens());
        assertEquals(100, body.getMemoryExtractMaxMessages());
        assertEquals(List.of("semantic"), body.getMemoryStrategiesBuiltin());
        assertEquals("production", body.getTags().get(0).get("value"));
    }

    @Test
    void executesDataPlaneOperationsAndEncodesFilters() throws Exception {
        when(dataPlane.post(eq("/spaces/space/sessions"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"session\"}")));
        when(dataPlane.request(eq("GET"), eq("/spaces/space/memories"),
                isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success("{\"memories\":[],\"total\":0}")));

        assertEquals("session",
                client.createMemorySession("space", "session", "actor", "assistant").getId());

        MemoryListFilter filter = new MemoryListFilter();
        filter.setActorId("actor&limit=999");
        assertNotNull(client.listMemories("space", 5, 2, filter));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> query = ArgumentCaptor.forClass(Map.class);
        verify(dataPlane).request(eq("GET"), eq("/spaces/space/memories"),
                isNull(), isNull(), query.capture());
        assertEquals(List.of("actor&limit=999"), query.getValue().get("actor_id"));
        assertEquals(List.of("5"), query.getValue().get("limit"));
        assertEquals(List.of("2"), query.getValue().get("offset"));
    }

    @Test
    void sendsSessionMetadataInSyncAndAsyncCalls() throws Exception {
        when(dataPlane.post(eq("/spaces/space/sessions"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"session\"}")));

        Map<String, Object> metadata = Map.of("tenant", "example");
        client.createMemorySession("space", "session", "actor", "assistant", metadata);
        client.createMemorySessionAsync("space", "session", "actor", "assistant", metadata).block();

        ArgumentCaptor<CreateMemorySessionRequest> request =
                ArgumentCaptor.forClass(CreateMemorySessionRequest.class);
        verify(dataPlane, times(2)).post(eq("/spaces/space/sessions"), isNull(), request.capture());
        assertEquals(metadata, request.getAllValues().get(0).getMeta());
        assertEquals(metadata, request.getAllValues().get(1).getMeta());
    }

    @Test
    void asyncDataPlaneIsColdAndUsesTheSubscriberThread() throws Exception {
        AtomicReference<String> transportThread = new AtomicReference<>();
        RequestResult response = success("{\"id\":\"session\"}");
        when(dataPlane.post(eq("/spaces/space/sessions"), isNull(), any()))
                .thenReturn(Mono.defer(() -> {
                    transportThread.set(Thread.currentThread().getName());
                    return Mono.just(response);
                }));

        Mono<SessionInfo> operation = client.createMemorySessionAsync(
                "space", "session", "actor", "assistant");
        verifyNoInteractions(dataPlane);
        String subscriberThread = Thread.currentThread().getName();
        assertEquals("session", operation.block().getId());
        assertEquals(subscriberThread, transportThread.get(),
                "async transport must not be shifted to a blocking worker pool");
    }

    @Test
    void rejectsEmptyAndUnsupportedMessagesBeforeTransport() {
        assertThrows(
                IllegalArgumentException.class,
                () -> client.addMessages("space", "session", List.of()));
        assertThrows(
                IllegalArgumentException.class,
                () -> client.addMessages("space", "session", List.of("unsupported")));
        assertThrows(
                IllegalArgumentException.class,
                () -> client.addMessages("space", "session", java.util.Arrays.asList((Object) null)));
        assertThrows(
                IllegalArgumentException.class,
                () -> client.addMessages(
                        "space", "session", java.util.Collections.nCopies(101, "unsupported")));

        verifyNoInteractions(dataPlane);
    }

    @Test
    void failsClosedForUnsuccessfulDeletes() {
        when(dataPlane.delete("/spaces/space/memories/memory"))
                .thenReturn(Mono.just(RequestResult.builder()
                        .success(false).statusCode(403).error("denied").build()));

        APIException error = assertThrows(APIException.class,
                () -> client.deleteMemory("space", "memory"));
        assertEquals(403, error.getStatusCode());
    }

    @Test
    void closesInjectedTransportsIdempotently() {
        client.close();
        client.close();

        verify(controlPlane).close();
        verify(dataPlane).close();
    }

    @Test
    void listsSessionsWithFiltersAndPagination() throws Exception {
        when(dataPlane.request(eq("GET"), eq("/spaces/space/sessions"), isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success("{\"items\":[{\"id\":\"s-1\"},{\"id\":\"s-2\"}],\"total\":2}")));

        SessionListFilter filter = new SessionListFilter()
                .withActorId("actor-1")
                .withSessionIds(List.of("s-1", "s-2"));
        SessionListResponse sessions = client.listMemorySessions("space", 5, 10, filter);

        assertEquals(2, sessions.getTotal());
        assertEquals("s-1", sessions.getItems().get(0).getId());
        assertEquals("s-2", sessions.getItems().get(1).getId());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> query = ArgumentCaptor.forClass(Map.class);
        verify(dataPlane).request(eq("GET"), eq("/spaces/space/sessions"),
                isNull(), isNull(), query.capture());
        assertEquals(List.of("actor-1"), query.getValue().get("actor_id"));
        assertEquals(List.of("s-1,s-2"), query.getValue().get("session_id"));
        assertEquals(List.of("5"), query.getValue().get("limit"));
        assertEquals(List.of("10"), query.getValue().get("offset"));
    }

    @Test
    void listMemorySessionsDefaultPaginationHitsSpacePath() throws Exception {
        when(dataPlane.request(eq("GET"), eq("/spaces/space/sessions"), isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success("{\"items\":[],\"total\":0}")));

        client.listMemorySessions("space");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> query = ArgumentCaptor.forClass(Map.class);
        verify(dataPlane).request(eq("GET"), eq("/spaces/space/sessions"),
                isNull(), isNull(), query.capture());
        assertEquals(List.of("20"), query.getValue().get("limit"));
        assertEquals(List.of("0"), query.getValue().get("offset"));
    }

    @Test
    void getsSessionById() throws Exception {
        when(dataPlane.get("/spaces/space/sessions/session-1"))
                .thenReturn(Mono.just(success(
                        "{\"id\":\"session-1\",\"api_key\":\"key\",\"scope\":{\"actor_id\":\"a-1\"}}")));

        SessionInfo info = client.getMemorySession("space", "session-1");
        assertEquals("session-1", info.getId());
        assertEquals("key", info.getApiKey());
        assertEquals("a-1", info.getScope().get("actor_id"));
    }

    @Test
    void deleteSessionFailsClosed() {
        when(dataPlane.delete("/spaces/space/sessions/session-1"))
                .thenReturn(Mono.just(RequestResult.builder()
                        .success(false).statusCode(403).error("denied").build()));

        APIException error = assertThrows(APIException.class,
                () -> client.deleteMemorySession("space", "session-1"));
        assertEquals(403, error.getStatusCode());
    }

    @Test
    void createSessionSendsSessionAuthAndScope() throws Exception {
        when(dataPlane.post(eq("/spaces/space/sessions"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"session\"}")));

        client.createMemorySession("space", "session", "actor", "assistant",
                Map.of("title", "t"), true, Map.of("project_id", "p-1"));

        ArgumentCaptor<CreateMemorySessionRequest> request =
                ArgumentCaptor.forClass(CreateMemorySessionRequest.class);
        verify(dataPlane).post(eq("/spaces/space/sessions"), isNull(), request.capture());
        assertEquals(Boolean.TRUE, request.getValue().getEnableSessionAuth());
        assertEquals("p-1", request.getValue().getScope().get("project_id"));
        assertEquals("t", request.getValue().getMeta().get("title"));
    }

    @Test
    void addMessagesSendsCustomExtractPrompt() throws Exception {
        when(dataPlane.post(eq("/spaces/space/sessions/session-1/messages"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"messages\":[],\"count\":0}")));

        client.addMessages("space", "session-1",
                List.of(new TextMessage("user", "hello")),
                null, null, false, "focus on preferences");

        ArgumentCaptor<AddMessagesRequest> request = ArgumentCaptor.forClass(AddMessagesRequest.class);
        verify(dataPlane).post(eq("/spaces/space/sessions/session-1/messages"), isNull(), request.capture());
        assertEquals("focus on preferences", request.getValue().getCustomExtractPrompt());
    }

    @Test
    void typedMessagesCarryIdAndSkipExtract() throws Exception {
        when(dataPlane.post(eq("/spaces/space/sessions/session-1/messages"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"messages\":[],\"count\":1}")));

        TextMessage message = new TextMessage("user", "hello");
        message.setId("fixed-id");
        message.setSkipExtract(true);
        client.addMessages("space", "session-1", List.of(message));

        ArgumentCaptor<AddMessagesRequest> request = ArgumentCaptor.forClass(AddMessagesRequest.class);
        verify(dataPlane).post(eq("/spaces/space/sessions/session-1/messages"), isNull(), request.capture());
        Map<String, Object> sent = request.getValue().getMessages().get(0);
        assertEquals("fixed-id", sent.get("id"));
        assertEquals(Boolean.TRUE, sent.get("skip_extract"));
    }

    @Test
    void listMessagesSendsOrderSortByAndCursor() throws Exception {
        when(dataPlane.request(eq("GET"), eq("/spaces/space/sessions/session-1/messages"),
                isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success(
                        "{\"items\":[],\"total\":0,\"next_cursor\":\"tok\",\"has_more\":true}")));

        MessageListFilter filter = new MessageListFilter()
                .withOrder("desc")
                .withSortBy("seq")
                .withCursor("prev-token");
        MessageListResponse response = client.listMessages("space", "session-1", 10, 0, filter);

        assertEquals("tok", response.getNextCursor());
        assertEquals(Boolean.TRUE, response.getHasMore());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> query = ArgumentCaptor.forClass(Map.class);
        verify(dataPlane).request(eq("GET"), eq("/spaces/space/sessions/session-1/messages"),
                isNull(), isNull(), query.capture());
        assertEquals(List.of("desc"), query.getValue().get("order"));
        assertEquals(List.of("seq"), query.getValue().get("sort_by"));
        assertEquals(List.of("prev-token"), query.getValue().get("cursor"));
        assertEquals(List.of("10"), query.getValue().get("limit"));
    }

    @Test
    void searchMemoriesSendsNewFilterFields() throws Exception {
        when(dataPlane.post(eq("/spaces/space/memories/search"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"results\":[],\"total\":0}")));

        MemorySearchFilter filter = new MemorySearchFilter();
        filter.setQuery("preference");
        filter.setOnlyActived(true);
        filter.setRerank(false);
        filter.setScope(Map.of("actor_id", "a-1"));
        client.searchMemories("space", filter);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> body = ArgumentCaptor.forClass(Map.class);
        verify(dataPlane).post(eq("/spaces/space/memories/search"), isNull(), body.capture());
        assertEquals(Boolean.TRUE, body.getValue().get("only_actived"));
        assertEquals(Boolean.FALSE, body.getValue().get("rerank"));
        assertEquals(Map.of("actor_id", "a-1"), body.getValue().get("scope"));
    }

    @Test
    void listMemoriesSerializesScopeAsJsonInQuery() throws Exception {
        when(dataPlane.request(eq("GET"), eq("/spaces/space/memories"), isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success("{\"items\":[],\"total\":0}")));

        MemoryListFilter filter = new MemoryListFilter();
        filter.setScope(Map.of("actor_id", "a-1"));
        client.listMemories("space", 10, 0, filter);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> query = ArgumentCaptor.forClass(Map.class);
        verify(dataPlane).request(eq("GET"), eq("/spaces/space/memories"),
                isNull(), isNull(), query.capture());
        assertEquals(List.of("{\"actor_id\":\"a-1\"}"), query.getValue().get("scope"));
    }

    @Test
    void createMemorySendsBodyAndValidates() throws Exception {
        when(dataPlane.post(eq("/spaces/space/memories"), isNull(), any()))
                .thenReturn(Mono.just(success(
                        "{\"id\":\"mem-1\",\"content\":\"c\",\"meta\":{\"k\":\"v\"},"
                                + "\"scope\":{\"actor_id\":\"a-1\"}}")));

        CreateMemoryRequest request = new CreateMemoryRequest()
                .withContent("User prefers Java")
                .withStrategyType("semantic")
                .withStrategyId("456e7890-e89b-12d3-a456-426614174000")
                .withActorId("a-1")
                .withMeta(Map.of("k", "v"))
                .withScope(Map.of("actor_id", "a-1"));
        MemoryInfo memory = client.createMemory("space", request);

        assertEquals("mem-1", memory.getId());
        assertEquals("v", ((Map<?, ?>) memory.getMeta()).get("k"));
        assertEquals("a-1", memory.getScope().get("actor_id"));

        ArgumentCaptor<CreateMemoryRequest> captor = ArgumentCaptor.forClass(CreateMemoryRequest.class);
        verify(dataPlane).post(eq("/spaces/space/memories"), isNull(), captor.capture());
        assertEquals("semantic", captor.getValue().getStrategyType());

        // Validation fails before transport
        assertThrows(IllegalArgumentException.class,
                () -> client.createMemory("space", new CreateMemoryRequest()));
        assertThrows(IllegalArgumentException.class,
                () -> client.createMemory("space", new CreateMemoryRequest().withContent("c")));
        assertThrows(IllegalArgumentException.class, () -> client.createMemory("space",
                new CreateMemoryRequest().withContent("c").withStrategyType("semantic")));
        assertThrows(IllegalArgumentException.class, () -> client.createMemory("space", null));
    }

    @Test
    void updateMemorySendsBodyAndValidates() throws Exception {
        when(dataPlane.put(eq("/spaces/space/memories/mem-1"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"id\":\"mem-1\",\"content\":\"updated\"}")));

        MemoryInfo memory = client.updateMemory("space", "mem-1",
                new UpdateMemoryRequest().withContent("updated"));
        assertEquals("updated", memory.getContent());

        ArgumentCaptor<UpdateMemoryRequest> captor = ArgumentCaptor.forClass(UpdateMemoryRequest.class);
        verify(dataPlane).put(eq("/spaces/space/memories/mem-1"), isNull(), captor.capture());
        assertEquals("updated", captor.getValue().getContent());

        assertThrows(IllegalArgumentException.class, () -> client.updateMemory(
                "space", "mem-1", new UpdateMemoryRequest()));
        assertThrows(IllegalArgumentException.class, () -> client.updateMemory("space", "mem-1", null));
    }

    @Test
    void profileMemLifecycleSendsBodiesAndValidates() throws Exception {
        when(dataPlane.post(eq("/spaces/space/profiles"), isNull(), any()))
                .thenReturn(Mono.just(success(
                        "{\"profile_id\":\"p-1\",\"scope\":\"actor_id:a-1\",\"schema\":[{\"name\":\"n\"}]}")));
        when(dataPlane.get("/spaces/space/profiles/p-1"))
                .thenReturn(Mono.just(success("{\"profile_id\":\"p-1\"}")));
        when(dataPlane.put(eq("/spaces/space/profiles/p-1"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"profile_id\":\"p-1\"}")));

        CreateProfileMemRequest create = new CreateProfileMemRequest()
                .withTemplateId("t-1")
                .withScope("actor_id:a-1")
                .withSchema(List.of(new ProfileMemValue("n", "v")));
        ProfileMemInfo created = client.createProfileMem("space", create);
        assertEquals("p-1", created.getProfileId());

        ArgumentCaptor<CreateProfileMemRequest> createCaptor =
                ArgumentCaptor.forClass(CreateProfileMemRequest.class);
        verify(dataPlane).post(eq("/spaces/space/profiles"), isNull(), createCaptor.capture());
        assertEquals("t-1", createCaptor.getValue().getTemplateId());
        assertEquals("actor_id:a-1", createCaptor.getValue().getScope());

        assertEquals("p-1", client.getProfileMem("space", "p-1").getProfileId());

        UpdateProfileMemRequest update = new UpdateProfileMemRequest()
                .withSchema(List.of(new ProfileMemValue("n", "v2")));
        assertEquals("p-1", client.updateProfileMem("space", "p-1", update).getProfileId());

        ArgumentCaptor<UpdateProfileMemRequest> updateCaptor =
                ArgumentCaptor.forClass(UpdateProfileMemRequest.class);
        verify(dataPlane).put(eq("/spaces/space/profiles/p-1"), isNull(), updateCaptor.capture());
        assertEquals("v2", updateCaptor.getValue().getSchema().get(0).getValue());

        // Validation: bad scope locator, missing template, missing schema
        assertThrows(IllegalArgumentException.class, () -> client.createProfileMem("space",
                new CreateProfileMemRequest().withTemplateId("t")
                        .withScope("no-colon-here")
                        .withSchema(List.of(new ProfileMemValue("n", "v")))));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileMem("space",
                new CreateProfileMemRequest().withScope("actor_id:a-1")
                        .withSchema(List.of(new ProfileMemValue("n", "v")))));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileMem("space",
                new CreateProfileMemRequest().withTemplateId("t").withScope("actor_id:a-1")));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileMem("space", null));
        assertThrows(IllegalArgumentException.class, () -> client.updateProfileMem(
                "space", "p-1", new UpdateProfileMemRequest()));
    }

    @Test
    void listProfileMemsBuildsQuery() throws Exception {
        when(dataPlane.request(eq("GET"), eq("/spaces/space/profiles"), isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success(
                        "{\"items\":[{\"profile_id\":\"p-1\"}],\"size\":1,\"total\":1}")));

        ProfileMemListFilter filter = new ProfileMemListFilter()
                .withTemplateId("t-1")
                .withScope("actor_id:a-1")
                .withStartTime(1000L)
                .withEndTime(2000L);
        ProfileMemListResponse response = client.listProfileMems("space", 5, 0, filter);

        assertEquals(1, response.getTotal());
        assertEquals("p-1", response.getItems().get(0).getProfileId());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> query = ArgumentCaptor.forClass(Map.class);
        verify(dataPlane).request(eq("GET"), eq("/spaces/space/profiles"),
                isNull(), isNull(), query.capture());
        assertEquals(List.of("t-1"), query.getValue().get("template_id"));
        assertEquals(List.of("actor_id:a-1"), query.getValue().get("scope"));
        assertEquals(List.of("1000"), query.getValue().get("start_time"));
        assertEquals(List.of("2000"), query.getValue().get("end_time"));
        assertEquals(List.of("5"), query.getValue().get("limit"));
    }

    @Test
    void deleteProfileMemFailsClosed() {
        when(dataPlane.delete("/spaces/space/profiles/p-1"))
                .thenReturn(Mono.just(RequestResult.builder()
                        .success(false).statusCode(403).error("denied").build()));

        APIException error = assertThrows(APIException.class,
                () -> client.deleteProfileMem("space", "p-1"));
        assertEquals(403, error.getStatusCode());
    }

    @Test
    void profileTemplateLifecycleSendsBodiesAndValidates() throws Exception {
        // Profile templates live on the control plane (AK/SK signed).
        when(controlPlane.post(eq("/spaces/space/profile-templates"), isNull(), any()))
                .thenReturn(Mono.just(success(
                        "{\"template_id\":\"t-1\",\"enabled\":true,\"schema\":[{\"name\":\"n\"}]}")));
        when(controlPlane.get("/spaces/space/profile-templates/t-1"))
                .thenReturn(Mono.just(success("{\"template_id\":\"t-1\",\"prompt\":\"p\"}")));
        when(controlPlane.put(eq("/spaces/space/profile-templates/t-1"), isNull(), any()))
                .thenReturn(Mono.just(success("{\"template_id\":\"t-1\",\"enabled\":false}")));

        CreateProfileTemplateRequest create = new CreateProfileTemplateRequest()
                .withName("user-profile")
                .withScopeKeys(List.of("actor_id"))
                .withPrompt("prompt")
                .withSchema(List.of(new ProfileTemplateSchema("n", "text")))
                .withEnabled(true);
        ProfileTemplateInfo created = client.createProfileTemplate("space", create);
        assertEquals("t-1", created.getTemplateId());
        assertEquals(Boolean.TRUE, created.getEnabled());

        ArgumentCaptor<CreateProfileTemplateRequest> createCaptor =
                ArgumentCaptor.forClass(CreateProfileTemplateRequest.class);
        verify(controlPlane).post(eq("/spaces/space/profile-templates"), isNull(), createCaptor.capture());
        assertEquals("user-profile", createCaptor.getValue().getName());
        assertEquals(List.of("actor_id"), createCaptor.getValue().getScopeKeys());

        assertEquals("p", client.getProfileTemplate("space", "t-1").getPrompt());

        UpdateProfileTemplateRequest update = new UpdateProfileTemplateRequest()
                .withEnabled(false);
        assertEquals(Boolean.FALSE, client.updateProfileTemplate("space", "t-1", update).getEnabled());

        ArgumentCaptor<UpdateProfileTemplateRequest> updateCaptor =
                ArgumentCaptor.forClass(UpdateProfileTemplateRequest.class);
        verify(controlPlane).put(eq("/spaces/space/profile-templates/t-1"), isNull(), updateCaptor.capture());
        assertEquals(Boolean.FALSE, updateCaptor.getValue().getEnabled());

        // Validation: blank name, prompt, scope keys, schema
        assertThrows(IllegalArgumentException.class, () -> client.createProfileTemplate("space",
                new CreateProfileTemplateRequest().withPrompt("p")
                        .withScopeKeys(List.of("actor_id"))
                        .withSchema(List.of(new ProfileTemplateSchema("n", "text")))));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileTemplate("space",
                new CreateProfileTemplateRequest().withName("n")
                        .withScopeKeys(List.of("actor_id"))
                        .withSchema(List.of(new ProfileTemplateSchema("n", "text")))));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileTemplate("space",
                new CreateProfileTemplateRequest().withName("n").withPrompt("p")
                        .withSchema(List.of(new ProfileTemplateSchema("n", "text")))));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileTemplate("space",
                new CreateProfileTemplateRequest().withName("n").withPrompt("p")
                        .withScopeKeys(List.of("actor_id", "actor_id"))));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileTemplate("space",
                new CreateProfileTemplateRequest().withName("n").withPrompt("p")
                        .withScopeKeys(List.of("actor_id"))));
        assertThrows(IllegalArgumentException.class, () -> client.createProfileTemplate("space", null));
    }

    @Test
    void listProfileTemplatesJoinsScopeKeys() throws Exception {
        when(controlPlane.request(eq("GET"), eq("/spaces/space/profile-templates"),
                isNull(), isNull(), anyMap()))
                .thenReturn(Mono.just(success(
                        "{\"items\":[{\"template_id\":\"t-1\"}],\"size\":1,\"total\":1}")));

        ProfileTemplateListFilter filter = new ProfileTemplateListFilter()
                .withTemplateId("t-1")
                .withScopeKeys(List.of("actor_id", "session_id"));
        ProfileTemplateListResponse response = client.listProfileTemplates("space", 20, 0, filter);

        assertEquals("t-1", response.getItems().get(0).getTemplateId());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, List<String>>> query = ArgumentCaptor.forClass(Map.class);
        verify(controlPlane).request(eq("GET"), eq("/spaces/space/profile-templates"),
                isNull(), isNull(), query.capture());
        assertEquals(List.of("t-1"), query.getValue().get("template_id"));
        assertEquals(List.of("actor_id,session_id"), query.getValue().get("scope_keys"));
        assertEquals(List.of("20"), query.getValue().get("limit"));
    }

    @Test
    void deleteProfileTemplateFailsClosed() {
        when(controlPlane.delete("/spaces/space/profile-templates/t-1"))
                .thenReturn(Mono.just(RequestResult.builder()
                        .success(false).statusCode(403).error("denied").build()));

        APIException error = assertThrows(APIException.class,
                () -> client.deleteProfileTemplate("space", "t-1"));
        assertEquals(403, error.getStatusCode());
    }

    private static RequestResult success(String json) throws Exception {
        return RequestResult.builder()
                .success(true)
                .statusCode(200)
                .data(JsonUtils.MAPPER.readTree(json))
                .build();
    }
}
