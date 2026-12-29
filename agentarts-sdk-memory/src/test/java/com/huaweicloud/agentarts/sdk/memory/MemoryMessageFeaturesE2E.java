package com.huaweicloud.agentarts.sdk.memory;

import com.huaweicloud.agentarts.sdk.memory.model.MessageBatchResponse;
import com.huaweicloud.agentarts.sdk.memory.model.MessageInfo;
import com.huaweicloud.agentarts.sdk.memory.model.MessageListFilter;
import com.huaweicloud.agentarts.sdk.memory.model.MessageListResponse;
import com.huaweicloud.agentarts.sdk.memory.model.SessionInfo;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo;
import com.huaweicloud.agentarts.sdk.memory.model.TextMessage;

import java.util.ArrayList;
import java.util.List;

/**
 * Standalone end-to-end check for the message APIs added in this change:
 * {@code custom_extract_prompt} on add-messages, message-level {@code id} and
 * {@code skip_extract}, and the order / sort_by / cursor pagination parameters
 * on list-messages (next_cursor / has_more).
 *
 * <p>Requires env vars: HUAWEICLOUD_SDK_AK, HUAWEICLOUD_SDK_SK,
 * HUAWEICLOUD_SDK_REGION (see agentarts-e2e.env). Creates an isolated space and
 * session, writes five messages, pages through them with cursors, then deletes
 * the space.
 *
 * <p>Run with: {@code mvn -pl agentarts-sdk-memory -am test-compile
 * exec:java -Dexec.classpathScope=test
 * -Dexec.mainClass=com.huaweicloud.agentarts.sdk.memory.MemoryMessageFeaturesE2E}
 */
public class MemoryMessageFeaturesE2E {

    private static final int MESSAGE_COUNT = 5;

    public static void main(String[] args) {
        String ak = System.getenv("HUAWEICLOUD_SDK_AK");
        String sk = System.getenv("HUAWEICLOUD_SDK_SK");
        String region = System.getenv().getOrDefault("HUAWEICLOUD_SDK_REGION", "cn-southwest-2");
        if (ak == null || ak.isBlank() || sk == null || sk.isBlank()) {
            System.err.println("FAIL: set HUAWEICLOUD_SDK_AK and HUAWEICLOUD_SDK_SK.");
            System.exit(2);
        }

        System.out.println("region = " + region);

        MemoryClient controlClient = new MemoryClient(region, null);
        MemoryClient client = null;
        SpaceInfo space = null;
        try {
            space = controlClient.createSpace(
                    "e2e-message-features-" + System.currentTimeMillis(),
                    168, "e2e: custom_extract_prompt, skip_extract, cursor pagination",
                    null, null, null, null, true, null, null, List.of("semantic"), null);
            if (space == null || space.getId() == null) {
                System.err.println("FAIL: createSpace returned no id");
                System.exit(1);
            }
            System.out.println("createSpace OK -> " + space.getId());
            String apiKey = space.getApiKey() != null ? space.getApiKey().toString() : null;
            client = new MemoryClient(region, apiKey);

            SessionInfo session = client.createMemorySession(
                    space.getId(), null, "e2e-actor", null);
            assertNotNull(session, "createMemorySession");
            assertNotNull(session.getId(), "session id");
            System.out.println("createMemorySession OK -> " + session.getId());

            // 1. Add messages: fixed id + skip_extract on the first, custom prompt on the batch.
            List<Object> batch = new ArrayList<>();
            TextMessage first = new TextMessage("user", "e2e message zero, skipped by extraction");
            first.setId("e2e-fixed-msg-id-0001");
            first.setSkipExtract(true);
            batch.add(first);
            for (int i = 1; i < MESSAGE_COUNT; i++) {
                batch.add(new TextMessage("user", "e2e message number " + i));
            }
            // Server rule: custom_extract_prompt requires is_force_extract=true.
            MessageBatchResponse added = client.addMessages(
                    space.getId(), session.getId(), batch,
                    null, null, true, "Only extract long-term preferences; ignore e2e noise");
            assertNotNull(added, "addMessages");
            assertEquals(MESSAGE_COUNT, added.getItems().size(), "message count");
            MessageInfo firstEcho = added.getItems().get(0);
            assertEquals("e2e-fixed-msg-id-0001", firstEcho.getId(), "fixed id echoed");
            assertEquals(Boolean.TRUE, firstEcho.getSkipExtract(), "skip_extract echoed");
            System.out.println("addMessages OK -> count=" + added.getCount()
                    + " firstId=" + firstEcho.getId()
                    + " skip_extract=" + firstEcho.getSkipExtract());

            // 2. Show one message (path with fixed id).
            MessageInfo single = client.getMessage(
                    firstEcho.getId(), space.getId(), session.getId());
            assertNotNull(single, "getMessage");
            assertEquals("e2e-fixed-msg-id-0001", single.getId(), "getMessage id");
            System.out.println("getMessage OK -> id=" + single.getId() + " seq=" + single.getSeq());

            // 3. List in descending order: newest first.
            MessageListResponse desc = client.listMessages(
                    space.getId(), session.getId(), 10, 0,
                    new MessageListFilter().withOrder("desc").withSortBy("seq"));
            assertNotNull(desc, "listMessages desc");
            assertEquals(MESSAGE_COUNT, desc.getItems().size(), "desc count");
            assertTrue(desc.getItems().get(0).getSeq() > desc.getItems().get(4).getSeq(),
                    "desc ordering by seq");
            System.out.println("listMessages(desc) OK -> count=" + desc.getItems().size()
                    + " has_more=" + desc.getHasMore());

            // 4. Cursor pagination: two pages of two, then a final page.
            int seen = 0;
            String cursor = null;
            int pages = 0;
            while (pages < 10) {
                MessageListFilter page = new MessageListFilter().withOrder("asc").withSortBy("seq");
                if (cursor != null) {
                    page.withCursor(cursor);
                }
                MessageListResponse resp = client.listMessages(
                        space.getId(), session.getId(), 2, 0, page);
                assertNotNull(resp, "listMessages page");
                seen += resp.getItems() == null ? 0 : resp.getItems().size();
                pages++;
                boolean more = Boolean.TRUE.equals(resp.getHasMore());
                System.out.println("page " + pages + " -> items="
                        + (resp.getItems() == null ? 0 : resp.getItems().size())
                        + " has_more=" + more
                        + " next_cursor=" + (resp.getNextCursor() == null ? "null" : "present"));
                if (!more) {
                    break;
                }
                cursor = resp.getNextCursor();
                assertNotNull(cursor, "next_cursor while has_more=true");
            }
            assertEquals(MESSAGE_COUNT, seen, "cursor pagination total");
            assertTrue(pages >= 3, "expected at least 3 pages with limit=2");

            System.out.println("PASS: add-messages custom prompt / id / skip_extract and cursor pagination all OK.");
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
