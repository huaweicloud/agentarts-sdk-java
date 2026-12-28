package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayCredentialProviderConfiguration;

import java.io.IOException;
import java.util.Map;

/**
 * TEMPORARY SUPPLEMENT — carry the CLI's verbatim {@code credential_provider_configuration} JSON map.
 *
 * <p>Upstream has not released a model that can carry what the CLI sends: {@code gateway
 * create-gateway-target}/{@code update-gateway-target} accept an arbitrary
 * {@code --credential-provider-configuration} JSON object (defaulting to
 * {@code {"credential_provider_type":"none"}}) and the legacy {@code GatewayClient} posted that map
 * verbatim. The generated {@link CoreGatewayCredentialProviderConfiguration} only declares
 * {@code credential_provider_type}/{@code credential_provider}, so binding the user's map to it
 * silently drops every other key. Because this change must go to test (转测) before upstream catches
 * up, the raw map is carried here temporarily and emitted unchanged.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the class extends the generated model, so
 * {@code CreateCoreGatewayTargetRequestBody.withCredentialProviderConfiguration(...)} and the update
 * body accept it as-is, and the generated request is serialized by the shared upstream HcClient. The
 * upstream mapper has no {@code USE_STATIC_TYPING}, so Jackson honours the {@code @JsonSerialize} on the
 * runtime subclass (asserted by {@code SupplementSerializationTest}). The serializer writes the captured
 * map directly — no pre-filtering of the configuration map.</p>
 *
 * <p>DELETE THIS CLASS and bind straight to the generated {@link CoreGatewayCredentialProviderConfiguration}
 * once upstream can carry the verbatim configuration (or the CLI contract moves to the typed model).</p>
 */
@JsonSerialize(using = CoreGatewayCredentialProviderConfigurationEx.Serializer.class)
public class CoreGatewayCredentialProviderConfigurationEx extends CoreGatewayCredentialProviderConfiguration {

    private final Map<String, Object> raw;

    public CoreGatewayCredentialProviderConfigurationEx(Map<String, Object> raw) {
        this.raw = raw;
    }

    public Map<String, Object> getRaw() {
        return raw;
    }

    /** Emits the captured configuration map verbatim, exactly as the legacy client posted it. */
    public static class Serializer extends StdSerializer<CoreGatewayCredentialProviderConfigurationEx> {

        public Serializer() {
            super(CoreGatewayCredentialProviderConfigurationEx.class);
        }

        @Override
        public void serialize(CoreGatewayCredentialProviderConfigurationEx value, JsonGenerator gen,
                              SerializerProvider provider) throws IOException {
            gen.writeObject(value.getRaw());
        }
    }
}