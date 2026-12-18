package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunAuthorizerConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunIdentityCreateReqBody;

import java.io.IOException;

/**
 * TEMPORARY SUPPLEMENT — drop unconfigured authorizer blocks from {@code identity_configuration}.
 *
 * <p>Upstream has not fixed this yet: the CLI init template writes placeholder {@code custom_jwt}
 * ({@code discovery_url: null}) and {@code key_auth} ({@code api_keys: []}) blocks. The previous client
 * forwarded them as a raw Map, so {@code discovery_url} travelled as an explicit JSON null and
 * {@code POST /v1/core/runtimes} accepted it. Every field on the generated models is annotated
 * {@code @JsonInclude(NON_NULL)}, so typed binding drops the null key entirely — and the service
 * then rejects the create with "Discovery URL length must be between 1 and 2048 characters".
 * Because this change must go to test (转测) before upstream catches up, the placeholder handling
 * is supplied here temporarily: an unconfigured {@code custom_jwt} (discovery_url null/blank) and
 * an unconfigured {@code key_auth} (api_keys null/empty) are not sent; when both go,
 * {@code authorizer_configuration} itself is not sent. A configured block is preserved verbatim.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the class extends the generated model, so
 * {@code CreateCoreRuntimeRequestBody.withIdentityConfiguration(CoreRunIdentityCreateReqBody)}
 * accepts it as-is and {@code AgentArtsClient.createCoreRuntime} serializes it with the shared
 * upstream HcClient. The upstream mapper has no {@code USE_STATIC_TYPING}, so Jackson honours the
 * {@code @JsonSerialize} on the runtime subclass (asserted by {@code SupplementSerializationTest}).
 * The serializer delegates to the generated parent's own bean serializer for a sanitized copy, so
 * configured blocks keep exactly the generated wire format and the bound instance is never
 * mutated.</p>
 *
 * <p>DELETE THIS CLASS and bind straight to the generated {@link CoreRunIdentityCreateReqBody}
 * once upstream fixes the placeholder handling.</p>
 */
@JsonSerialize(using = CoreRunIdentityCreateReqBodyEx.Serializer.class)
public class CoreRunIdentityCreateReqBodyEx extends CoreRunIdentityCreateReqBody {

    /**
     * Emits the generated parent's JSON minus the authorizer blocks the user never configured.
     * Delegates to the parent's bean serializer so kept blocks serialize exactly as upstream does.
     */
    public static class Serializer extends StdSerializer<CoreRunIdentityCreateReqBodyEx> {

        public Serializer() {
            super(CoreRunIdentityCreateReqBodyEx.class);
        }

        @Override
        public void serialize(CoreRunIdentityCreateReqBodyEx value, JsonGenerator gen,
                              SerializerProvider provider) throws IOException {
            CoreRunIdentityCreateReqBody sanitized = new CoreRunIdentityCreateReqBody()
                    .withAuthorizerType(value.getAuthorizerType());
            CoreRunAuthorizerConfiguration auth = value.getAuthorizerConfiguration();
            if (auth != null) {
                boolean keepJwt = auth.getCustomJwt() != null
                        && isConfigured(auth.getCustomJwt().getDiscoveryUrl());
                boolean keepKeyAuth = auth.getKeyAuth() != null
                        && auth.getKeyAuth().getApiKeys() != null
                        && !auth.getKeyAuth().getApiKeys().isEmpty();
                if (keepJwt || keepKeyAuth) {
                    CoreRunAuthorizerConfiguration kept = new CoreRunAuthorizerConfiguration();
                    if (keepJwt) {
                        kept.withCustomJwt(auth.getCustomJwt());
                    }
                    if (keepKeyAuth) {
                        kept.withKeyAuth(auth.getKeyAuth());
                    }
                    sanitized.withAuthorizerConfiguration(kept);
                }
            }
            provider.findValueSerializer(CoreRunIdentityCreateReqBody.class)
                    .serialize(sanitized, gen, provider);
        }

        private static boolean isConfigured(String value) {
            return value != null && !value.isBlank();
        }
    }
}