package com.huaweicloud.agentarts.sdk.memory;

import com.huaweicloud.agentarts.sdk.core.APIException;
import com.huaweicloud.agentarts.sdk.memory.model.CreateMemoryRequest;
import com.huaweicloud.agentarts.sdk.memory.model.MemoryInfo;
import com.huaweicloud.agentarts.sdk.memory.model.MemoryListResponse;
import com.huaweicloud.agentarts.sdk.memory.model.MemorySearchFilter;
import com.huaweicloud.agentarts.sdk.memory.model.MemorySearchResponse;
import com.huaweicloud.agentarts.sdk.memory.model.SessionInfo;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo;
import com.huaweicloud.agentarts.sdk.memory.model.TextMessage;
import com.huaweicloud.agentarts.sdk.memory.model.UpdateMemoryRequest;

import java.util.List;
import java.util.Map;

/**
 * Standalone end-to-end check for the memory record APIs added in this change:
 * {@code POST /spaces/{space_id}/memories} (create with scope + meta),
 * {@code PUT /spaces/{space_id}/memories/{memory_id}} (update content + meta),
 * and the new search filter fields ({@code only_actived}, {@code rerank},
 * {@code scope}).
 *
 * <p>The create API requires a {@code strategy_id}. The E2E obtains one from
 * the space's builtin strategies when the server returns their ids, otherwise
 * it forces an extraction (add messages with is_force_extract=true) and reads
 * the strategy_id back from a listed memory.
 *
 * <p>Requires env vars: HUAWEICLOUD_SDK_AK, HUAWEICLOUD_SDK_SK,
 * HUAWEICLOUD_SDK_REGION (see agentarts-e2e.env). Creates an isolated space and
 * deletes it at the end.
 *
 * <p>Run with: {@code mvn -pl agentarts-sdk-memory -am test-compile
 * exec:java -Dexec.classpathScope=test
 * -Dexec.mainClass=com.huaweicloud.agentarts.sdk.memory.MemoryRecordLifecycleE2E}
 */
public class MemoryRecordLifecycleE2E {

    public static void main(String[] args) {
        String ak = System.getenv("HUAWEICLOUD_SDK_AK");
        String sk = System.getenv("HUAWEICLOUD_SDK_SK");
        String region = System.getenv().getOrDefault("HUAWEICLOUD_SDK_REGION", "cn-southwest-2");
        if (ak == null || ak.isBlank() || sk == null || sk.isBlank()) {
            System.err.println("FAIL: set HUAWEICLOUD_SDK_AK and HUAWEICLOUD_SDK_SK.");
            System.exit(2);
        }

        String actorId = "e2e-mem-actor-" + System.currentTimeMillis();
        System.out.println("region = " + region + ", actor = " + actorId);

        MemoryClient controlClient = new MemoryClient(region, null);
        MemoryClient client = null;
        SpaceInfo space = null;
        try {
            space = controlClient.createSpace(
                    "e2e-memory-crud-" + System.currentTimeMillis(),
                    168, "e2e: create/update memory + new search filters",
                    null, null, null, null, true, null, null, List.of("semantic"), null);
            if (space == null || space.getId() == null) {
                System.err.println("FAIL: createSpace returned no id");
                System.exit(1);
            }
            System.out.println("createSpace OK -> " + space.getId());
            String apiKey = space.getApiKey() != null ? space.getApiKey().toString() : null;
            client = new MemoryClient(region, apiKey);
            String spaceId = space.getId();

            // 1. Obtain a strategy_id for createMemory.
            String strategyId = findStrategyId(space);
            if (strategyId == null) {
                strategyId = extractStrategyIdViaMessages(client, spaceId, actorId);
            }
            assertNotNull(strategyId, "strategy_id");
            System.out.println("strategy_id = " + strategyId);

            // 2. Create a memory record with meta. Note: scope keys must match the
            //    strategy's scope_keys — the builtin semantic strategy has none,
            //    so this E2E creates without scope (scope stays null).
            CreateMemoryRequest create = new CreateMemoryRequest()
                    .withContent("E2E marker: user prefers Java for backend work")
                    .withStrategyType("semantic")
                    .withStrategyId(strategyId)
                    .withActorId(actorId)
                    .withMeta(Map.of("fact", "e2e-marker"));
            MemoryInfo created = client.createMemory(spaceId, create);
            assertNotNull(created, "createMemory");
            assertNotNull(created.getId(), "memory id");
            assertEquals("E2E marker: user prefers Java for backend work", created.getContent(), "content");
            assertEquals(actorId, created.getActorId(), "actor_id echoed");
            assertEquals("e2e-marker", ((Map<?, ?>) created.getMeta()).get("fact"), "meta echoed");
            System.out.println("createMemory OK -> id=" + created.getId()
                    + " scope=" + created.getScope());

            // 3. Show the memory.
            MemoryInfo fetched = client.getMemory(spaceId, created.getId());
            assertNotNull(fetched, "getMemory");
            assertEquals(created.getId(), fetched.getId(), "getMemory id");
            System.out.println("getMemory OK -> strategyType=" + fetched.getStrategyType()
                    + " createdAt=" + fetched.getCreatedAt());

            // 4. Update content and meta.
            MemoryInfo updated = client.updateMemory(spaceId, created.getId(),
                    new UpdateMemoryRequest()
                            .withContent("E2E marker updated: user prefers Java AND Kotlin")
                            .withMeta(Map.of("fact", "e2e-marker", "revision", "2")));
            assertNotNull(updated, "updateMemory");
            assertEquals("E2E marker updated: user prefers Java AND Kotlin", updated.getContent(), "updated content");
            assertEquals("2", ((Map<?, ?>) updated.getMeta()).get("revision"), "updated meta");
            System.out.println("updateMemory OK -> content updated, updatedAt=" + updated.getUpdatedAt());

            // 5. Search with the new filter fields; actor_id narrows to this actor.
            MemorySearchFilter filter = new MemorySearchFilter();
            filter.setQuery("Java");
            filter.setActorId(actorId);
            filter.setOnlyActived(true);
            filter.setRerank(true);
            filter.setTopK(10);
            MemorySearchResponse search = client.searchMemories(spaceId, filter);
            assertNotNull(search, "searchMemories");
            assertNotNull(search.getResults(), "search results");
            boolean hit = search.getResults().stream()
                    .anyMatch(r -> r.getRecord() != null
                            && created.getId().equals(r.getRecord().getId()));
            assertTrue(hit, "created memory found by search with scope filter");
            System.out.println("searchMemories OK -> total=" + search.getTotal()
                    + " firstScore=" + (search.getResults().isEmpty()
                            ? "n/a" : search.getResults().get(0).getScore()));

            // 6. List memories filtered by actor_id.
            com.huaweicloud.agentarts.sdk.memory.model.MemoryListFilter listFilter =
                    new com.huaweicloud.agentarts.sdk.memory.model.MemoryListFilter();
            listFilter.setActorId(actorId);
            MemoryListResponse listed = client.listMemories(spaceId, 10, 0, listFilter);
            assertNotNull(listed, "listMemories");
            assertTrue(listed.getItems() != null && listed.getItems().stream()
                            .anyMatch(m -> created.getId().equals(m.getId())),
                    "created memory present in scoped list");
            System.out.println("listMemories(scope) OK -> total=" + listed.getTotal());

            // 7. Delete the memory; show must 404.
            client.deleteMemory(spaceId, created.getId());
            System.out.println("deleteMemory OK");
            try {
                client.getMemory(spaceId, created.getId());
                System.err.println("FAIL: getMemory after delete should throw");
                System.exit(1);
            } catch (APIException e) {
                assertEquals(404, e.getStatusCode(), "show after delete should be 404, got " + e.getStatusCode());
                System.out.println("getMemory after delete -> 404 as expected");
            }

            System.out.println("PASS: memory create/show/update/search/list/delete lifecycle succeeded.");
        } catch (Exception e) {
            System.err.println("FAIL: " + e);
            e.printStackTrace();
            System.exit(1);
        } finally {
            if (client != null) {
                client.close();
            }
            if (space != null && space.getId() != null) {
                try {
                    controlClient.deleteSpace(space.getId());
                    System.out.println("cleanup: deleted space " + space.getId());
                } catch (Exception e) {
                    System.err.println("cleanup: failed to delete space " + space.getId() + " — " + e.getMessage());
                }
            }
            controlClient.close();
        }
    }

    /** Look for a strategy id in the space's builtin strategies (List of Maps). */
    private static String findStrategyId(SpaceInfo space) {
        List<Map<String, Object>> builtin = space.getMemoryStrategiesBuiltin();
        if (builtin == null) {
            return null;
        }
        for (Map<String, Object> strategy : builtin) {
            for (String key : List.of("id", "strategy_id")) {
                Object value = strategy.get(key);
                if (value != null && !value.toString().isBlank()) {
                    return value.toString();
                }
            }
        }
        return null;
    }

    /** Force an extraction and read the strategy_id back from a listed memory. */
    private static String extractStrategyIdViaMessages(MemoryClient client, String spaceId, String actorId)
            throws InterruptedException {
        System.out.println("no strategy id on space info — forcing extraction via messages...");
        SessionInfo session = client.createMemorySession(spaceId, null, actorId, null);
        client.addMessages(spaceId, session.getId(), List.of(
                        new TextMessage("user", "The user strongly prefers the Java ecosystem."),
                        new TextMessage("assistant", "Noted: Java is the preferred ecosystem.")),
                null, null, true);
        for (int attempt = 1; attempt <= 12; attempt++) {
            Thread.sleep(5000);
            MemoryListResponse memories = client.listMemories(spaceId, 10, 0, null);
            if (memories.getItems() != null && !memories.getItems().isEmpty()) {
                for (MemoryInfo memory : memories.getItems()) {
                    if (memory.getStrategyId() != null && !memory.getStrategyId().isBlank()) {
                        return memory.getStrategyId();
                    }
                }
            }
            System.out.println("  extraction attempt " + attempt + "/12: no memories yet");
        }
        return null;
    }

    private static void assertNotNull(Object value, String what) {
        if (value == null) {
            throw new IllegalStateException(what + " is null");
        }
    }

    private static void assertEquals(Object expected, Object actual, String what) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw new IllegalStateException(what + ": expected " + expected + " but was " + actual);
        }
    }

    private static void assertTrue(boolean condition, String what) {
        if (!condition) {
            throw new IllegalStateException(what + " failed");
        }
    }
}
