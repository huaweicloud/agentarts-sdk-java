package com.huaweicloud.agentarts.sdk.memory;

import com.huaweicloud.agentarts.sdk.core.APIException;
import com.huaweicloud.agentarts.sdk.memory.model.SessionInfo;
import com.huaweicloud.agentarts.sdk.memory.model.SessionListFilter;
import com.huaweicloud.agentarts.sdk.memory.model.SessionListResponse;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo;

import java.util.List;
import java.util.Map;

/**
 * Standalone end-to-end check for the session lifecycle APIs against the real
 * AgentArts Memory data plane:
 * {@code POST /spaces/{space_id}/sessions} (with enable_session_auth + scope),
 * {@code GET /spaces/{space_id}/sessions/{session_id}},
 * {@code GET /spaces/{space_id}/sessions} (actor_id + session_id filters),
 * {@code DELETE /spaces/{space_id}/sessions/{session_id}}.
 *
 * <p>Requires env vars: HUAWEICLOUD_SDK_AK, HUAWEICLOUD_SDK_SK,
 * HUAWEICLOUD_SDK_REGION (see agentarts-e2e.env). Creates an isolated space,
 * exercises the four APIs, then deletes the space.
 *
 * <p>Run with: {@code mvn -pl agentarts-sdk-memory -am test-compile
 * exec:java -Dexec.classpathScope=test
 * -Dexec.mainClass=com.huaweicloud.agentarts.sdk.memory.MemorySessionLifecycleE2E}
 */
public class MemorySessionLifecycleE2E {

    public static void main(String[] args) {
        String ak = System.getenv("HUAWEICLOUD_SDK_AK");
        String sk = System.getenv("HUAWEICLOUD_SDK_SK");
        String region = System.getenv().getOrDefault("HUAWEICLOUD_SDK_REGION", "cn-southwest-2");
        if (ak == null || ak.isBlank() || sk == null || sk.isBlank()) {
            System.err.println("FAIL: set HUAWEICLOUD_SDK_AK and HUAWEICLOUD_SDK_SK.");
            System.exit(2);
        }

        String actorId = "e2e-actor-" + System.currentTimeMillis();
        System.out.println("region = " + region + ", actor = " + actorId);

        MemoryClient controlClient = new MemoryClient(region, null);
        MemoryClient client = null;
        SpaceInfo space = null;
        try {
            space = controlClient.createSpace(
                    "e2e-session-lifecycle-" + System.currentTimeMillis(),
                    168, "e2e: session list/show/delete + create auth/scope",
                    null, null, null, null, true, null, null, List.of("semantic"), null);
            if (space == null || space.getId() == null) {
                System.err.println("FAIL: createSpace returned no id");
                System.exit(1);
            }
            String apiKey = space.getApiKey() != null ? space.getApiKey().toString() : null;
            System.out.println("createSpace OK -> " + space.getId());
            client = new MemoryClient(region, apiKey);

            // 1. Create a session with session auth + scope + meta. Scope uses a
            //    preset dimension (actor_id) — custom keys must be registered in
            //    the space first. Some domains disable session auth server-side;
            //    then retry without it and skip the api_key assertion.
            Map<String, String> scope = Map.of("actor_id", actorId);
            SessionInfo created;
            boolean sessionAuthEnabled = true;
            try {
                created = client.createMemorySession(
                        space.getId(), null, actorId, "e2e-assistant",
                        Map.of("title", "e2e-session"), true, scope);
            } catch (APIException e) {
                System.out.println("enable_session_auth rejected by domain (HTTP " + e.getStatusCode()
                        + ") — retrying without session auth");
                sessionAuthEnabled = false;
                created = client.createMemorySession(
                        space.getId(), null, actorId, "e2e-assistant",
                        Map.of("title", "e2e-session"), null, scope);
            }
            assertNotNull(created, "createMemorySession");
            assertNotNull(created.getId(), "session id");
            assertEquals(actorId, created.getActorId(), "actor_id echoed");
            assertEquals(actorId, created.getScope().get("actor_id"), "scope echoed");
            if (sessionAuthEnabled) {
                assertNotNull(created.getApiKey(), "api_key should be returned when enable_session_auth=true");
                System.out.println("createMemorySession OK -> id=" + created.getId()
                        + " api_key=present(len=" + created.getApiKey().length() + ")"
                        + " scope=" + created.getScope());
            } else {
                System.out.println("createMemorySession OK -> id=" + created.getId()
                        + " scope=" + created.getScope() + " (session auth not asserted)");
            }

            final SessionInfo session = created;

            // 2. Show the session.
            SessionInfo fetched = client.getMemorySession(space.getId(), session.getId());
            assertNotNull(fetched, "getMemorySession");
            assertEquals(session.getId(), fetched.getId(), "session id from show");
            assertEquals(actorId, fetched.getScope().get("actor_id"), "scope from show");
            System.out.println("getMemorySession OK -> id=" + fetched.getId()
                    + " createdAt=" + fetched.getCreatedAt());

            // 3. List sessions filtered by actor_id and session_id multi-value.
            SessionListFilter filter = new SessionListFilter()
                    .withActorId(actorId)
                    .withSessionIds(List.of(session.getId(), "00000000-0000-0000-0000-000000000000"));
            SessionListResponse listed = client.listMemorySessions(space.getId(), 20, 0, filter);
            assertNotNull(listed, "listMemorySessions");
            assertTrue(listed.getTotal() >= 1, "at least one session for the actor");
            boolean found = listed.getItems() != null && listed.getItems().stream()
                    .anyMatch(s -> session.getId().equals(s.getId()));
            assertTrue(found, "created session present in list");
            System.out.println("listMemorySessions OK -> total=" + listed.getTotal()
                    + " limit=" + listed.getLimit() + " offset=" + listed.getOffset());

            // 4. Delete the session, then show must fail with 404.
            client.deleteMemorySession(space.getId(), session.getId());
            System.out.println("deleteMemorySession OK");
            try {
                client.getMemorySession(space.getId(), session.getId());
                System.err.println("FAIL: getMemorySession after delete should throw");
                System.exit(1);
            } catch (APIException e) {
                assertEquals(404, e.getStatusCode(), "show after delete should be 404, got " + e.getStatusCode());
                System.out.println("getMemorySession after delete -> 404 as expected");
            }

            System.out.println("PASS: session create/show/list/delete lifecycle succeeded.");
        } catch (Exception e) {
            System.err.println("FAIL: " + e);
            e.printStackTrace();
            System.exit(1);
        } finally {
            if (client != null) {
                client.close();
            }
            cleanup(controlClient, space);
        }
    }

    private static void cleanup(MemoryClient client, SpaceInfo space) {
        if (space != null && space.getId() != null) {
            try {
                client.deleteSpace(space.getId());
                System.out.println("cleanup: deleted space " + space.getId());
            } catch (Exception e) {
                System.err.println("cleanup: failed to delete space " + space.getId() + " — " + e.getMessage());
            }
        }
        client.close();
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
