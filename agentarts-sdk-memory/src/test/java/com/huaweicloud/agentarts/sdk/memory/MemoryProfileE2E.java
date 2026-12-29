package com.huaweicloud.agentarts.sdk.memory;

import com.huaweicloud.agentarts.sdk.core.APIException;
import com.huaweicloud.agentarts.sdk.memory.model.CreateProfileMemRequest;
import com.huaweicloud.agentarts.sdk.memory.model.CreateProfileTemplateRequest;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileMemInfo;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileMemListFilter;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileMemListResponse;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileMemSchema;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileMemValue;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileTemplateInfo;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileTemplateListFilter;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileTemplateListResponse;
import com.huaweicloud.agentarts.sdk.memory.model.ProfileTemplateSchema;
import com.huaweicloud.agentarts.sdk.memory.model.SpaceInfo;
import com.huaweicloud.agentarts.sdk.memory.model.UpdateProfileMemRequest;
import com.huaweicloud.agentarts.sdk.memory.model.UpdateProfileTemplateRequest;

import java.util.List;

/**
 * Standalone end-to-end check for the profile template and profile memory APIs
 * added in this change:
 * {@code /spaces/{space_id}/profile-templates} (create/list/show/update/delete)
 * and {@code /spaces/{space_id}/profiles} (create/list/show/update/delete).
 *
 * <p>Flow: create an enabled template (enum + text attributes) → show → list
 * (scope_keys filter) → update description → create a profile memory scoped to
 * one actor → show → list (template_id + scope filters) → update attribute
 * values → delete the profile memory → disable the template (required before
 * delete) → delete the template → verify via list.
 *
 * <p>Requires env vars: HUAWEICLOUD_SDK_AK, HUAWEICLOUD_SDK_SK,
 * HUAWEICLOUD_SDK_REGION (see agentarts-e2e.env). Creates an isolated space and
 * deletes it at the end.
 *
 * <p>Run with: {@code mvn -pl agentarts-sdk-memory -am test-compile
 * exec:java -Dexec.classpathScope=test
 * -Dexec.mainClass=com.huaweicloud.agentarts.sdk.memory.MemoryProfileE2E}
 */
public class MemoryProfileE2E {

    public static void main(String[] args) {
        String ak = System.getenv("HUAWEICLOUD_SDK_AK");
        String sk = System.getenv("HUAWEICLOUD_SDK_SK");
        String region = System.getenv().getOrDefault("HUAWEICLOUD_SDK_REGION", "cn-southwest-2");
        if (ak == null || ak.isBlank() || sk == null || sk.isBlank()) {
            System.err.println("FAIL: set HUAWEICLOUD_SDK_AK and HUAWEICLOUD_SDK_SK.");
            System.exit(2);
        }

        String actorId = "e2e-profile-actor-" + System.currentTimeMillis();
        String scope = "actor_id:" + actorId;
        System.out.println("region = " + region + ", scope = " + scope);

        MemoryClient controlClient = new MemoryClient(region, null);
        MemoryClient client = null;
        SpaceInfo space = null;
        try {
            space = controlClient.createSpace(
                    "e2e-profile-" + System.currentTimeMillis(),
                    168, "e2e: profile template + profile mem lifecycle",
                    null, null, null, null, true, null, null, List.of("semantic"), null);
            if (space == null || space.getId() == null) {
                System.err.println("FAIL: createSpace returned no id");
                System.exit(1);
            }
            System.out.println("createSpace OK -> " + space.getId());
            String apiKey = space.getApiKey() != null ? space.getApiKey().toString() : null;
            client = new MemoryClient(region, apiKey);
            String spaceId = space.getId();

            // ---- Profile template lifecycle ----

            // 1. Create an enabled template with two attributes.
            CreateProfileTemplateRequest createTemplate = new CreateProfileTemplateRequest()
                    .withName("e2e-user-profile")
                    .withScopeKeys(List.of("actor_id"))
                    .withDescription("e2e: extraction test template")
                    .withPrompt("Only record long-term stable user profile facts.")
                    .withSchema(List.of(
                            new ProfileTemplateSchema("preferred_language", "enum")
                                    .withDescription("preferred programming language")
                                    .withUpdatable(true)
                                    .withOptions(List.of("java", "python", "go")),
                            new ProfileTemplateSchema("response_style", "text")
                                    .withDescription("answer style preference")
                                    .withUpdatable(false)))
                    .withEnabled(true);
            ProfileTemplateInfo template = controlClient.createProfileTemplate(spaceId, createTemplate);
            assertNotNull(template, "createProfileTemplate");
            assertNotNull(template.getTemplateId(), "template id");
            assertEquals("e2e-user-profile", template.getName(), "template name");
            assertEquals(List.of("actor_id"), template.getScopeKeys(), "template scope keys");
            assertEquals(2, template.getSchema().size(), "template schema size");
            System.out.println("createProfileTemplate OK -> " + template.getTemplateId()
                    + " createdAt=" + template.getCreatedAt()
                    + " (create response omits enabled per API doc)");

            // 2. Show the template (full detail incl. prompt/schema/enabled).
            ProfileTemplateInfo shown = controlClient.getProfileTemplate(spaceId, template.getTemplateId());
            assertNotNull(shown, "getProfileTemplate");
            assertEquals("Only record long-term stable user profile facts.", shown.getPrompt(), "prompt from show");
            assertEquals(List.of("java", "python", "go"), shown.getSchema().get(0).getOptions(), "enum options");
            if (shown.getEnabled() != null) {
                assertEquals(Boolean.TRUE, shown.getEnabled(), "template enabled from show");
                System.out.println("getProfileTemplate OK -> enabled=" + shown.getEnabled());
            } else {
                System.out.println("getProfileTemplate OK -> prompt present, schema="
                        + shown.getSchema().size() + " (enabled not echoed)");
            }

            // 3. List templates filtered by scope_keys (comma-joined).
            ProfileTemplateListResponse templates = controlClient.listProfileTemplates(spaceId, 20, 0,
                    new ProfileTemplateListFilter().withScopeKeys(List.of("actor_id")));
            assertNotNull(templates, "listProfileTemplates");
            assertTrue(templates.getItems().stream()
                            .anyMatch(t -> template.getTemplateId().equals(t.getTemplateId())),
                    "created template in list");
            System.out.println("listProfileTemplates OK -> size=" + templates.getSize()
                    + " total=" + templates.getTotal());

            // 4. Update the template description.
            ProfileTemplateInfo updatedTemplate = controlClient.updateProfileTemplate(
                    spaceId, template.getTemplateId(),
                    new UpdateProfileTemplateRequest().withDescription("e2e: updated description"));
            assertEquals("e2e: updated description", updatedTemplate.getDescription(), "updated description");
            System.out.println("updateProfileTemplate OK -> updatedAt=" + updatedTemplate.getUpdatedAt());

            // ---- Profile memory lifecycle ----

            // 5. Create a profile memory from the template.
            CreateProfileMemRequest createMem = new CreateProfileMemRequest()
                    .withTemplateId(template.getTemplateId())
                    .withScope(scope)
                    .withSchema(List.of(
                            new ProfileMemValue("preferred_language", "java"),
                            new ProfileMemValue("response_style", "concise")));
            ProfileMemInfo profile = client.createProfileMem(spaceId, createMem);
            assertNotNull(profile, "createProfileMem");
            assertNotNull(profile.getProfileId(), "profile id");
            assertEquals(scope, profile.getScope(), "profile scope");
            assertEquals(2, profile.getSchema().size(), "profile schema size");
            ProfileMemSchema language = profile.getSchema().get(0);
            assertEquals("preferred_language", language.getName(), "attribute name");
            assertEquals("enum", language.getType(), "attribute type");
            assertEquals("java", language.getValue(), "attribute value");
            assertEquals(List.of("java", "python", "go"), language.getOptions(), "enum options on profile");
            System.out.println("createProfileMem OK -> " + profile.getProfileId()
                    + " createdAt=" + profile.getCreatedAt());

            // 6. Show the profile memory.
            ProfileMemInfo fetched = client.getProfileMem(spaceId, profile.getProfileId());
            assertNotNull(fetched, "getProfileMem");
            assertEquals(profile.getProfileId(), fetched.getProfileId(), "profile id from show");
            assertEquals("concise", fetched.getSchema().get(1).getValue(), "second attribute from show");
            System.out.println("getProfileMem OK -> scope=" + fetched.getScope());

            // 7. List profile memories filtered by template_id + scope.
            ProfileMemListResponse profiles = client.listProfileMems(spaceId, 20, 0,
                    new ProfileMemListFilter()
                            .withTemplateId(template.getTemplateId())
                            .withScope(scope));
            assertNotNull(profiles, "listProfileMems");
            assertEquals(1, profiles.getTotal(), "one profile for the scope");
            assertEquals(profile.getProfileId(), profiles.getItems().get(0).getProfileId(), "profile in list");
            System.out.println("listProfileMems OK -> size=" + profiles.getSize()
                    + " total=" + profiles.getTotal());

            // 8. Update attribute values.
            ProfileMemInfo updated = client.updateProfileMem(spaceId, profile.getProfileId(),
                    new UpdateProfileMemRequest().withSchema(List.of(
                            new ProfileMemValue("preferred_language", "go"))));
            assertEquals("go", updated.getSchema().get(0).getValue(), "updated attribute value");
            assertEquals("concise", updated.getSchema().get(1).getValue(), "untouched attribute kept");
            System.out.println("updateProfileMem OK -> preferred_language=go");

            // 9. Delete the profile memory, then show must 404. The list total may
            //    lag (tombstone/eventual consistency) — poll it briefly as a
            //    secondary check only.
            client.deleteProfileMem(spaceId, profile.getProfileId());
            System.out.println("deleteProfileMem OK");
            try {
                client.getProfileMem(spaceId, profile.getProfileId());
                System.err.println("FAIL: getProfileMem after delete should throw");
                System.exit(1);
            } catch (APIException e) {
                assertEquals(404, e.getStatusCode(), "show after delete should be 404, got " + e.getStatusCode());
                System.out.println("getProfileMem after delete -> 404 as expected");
            }
            for (int attempt = 1; attempt <= 10; attempt++) {
                ProfileMemListResponse afterDelete = client.listProfileMems(spaceId, 20, 0,
                        new ProfileMemListFilter().withScope(scope));
                Integer rawTotal = afterDelete.getTotal();
                System.out.println("listProfileMems after delete (attempt " + attempt + ") -> total="
                        + rawTotal + " size=" + afterDelete.getSize()
                        + " itemIds=" + (afterDelete.getItems() == null ? "null"
                                : afterDelete.getItems().stream().map(ProfileMemInfo::getProfileId).toList()));
                if (rawTotal != null && rawTotal == 0) {
                    break;
                }
                Thread.sleep(1000);
            }
            System.out.println("PASS note: deletion verified via 404 on show; list settling is informational.");

            // ---- Template cleanup (disable, then delete) ----

            // 10. Disable the template — required before deletion.
            ProfileTemplateInfo disabled = controlClient.updateProfileTemplate(
                    spaceId, template.getTemplateId(),
                    new UpdateProfileTemplateRequest().withEnabled(false));
            assertEquals(Boolean.FALSE, disabled.getEnabled(), "template disabled");
            System.out.println("updateProfileTemplate(enabled=false) OK");

            // 11. Delete the template, then list must not contain it.
            controlClient.deleteProfileTemplate(spaceId, template.getTemplateId());
            System.out.println("deleteProfileTemplate OK");
            ProfileTemplateListResponse templatesAfter = controlClient.listProfileTemplates(spaceId, 20, 0, null);
            assertTrue(templatesAfter.getItems() == null || templatesAfter.getItems().stream()
                            .noneMatch(t -> template.getTemplateId().equals(t.getTemplateId())),
                    "template gone after delete");
            System.out.println("listProfileTemplates after delete -> total=" + templatesAfter.getTotal());

            System.out.println("PASS: profile template and profile memory lifecycle succeeded.");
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
