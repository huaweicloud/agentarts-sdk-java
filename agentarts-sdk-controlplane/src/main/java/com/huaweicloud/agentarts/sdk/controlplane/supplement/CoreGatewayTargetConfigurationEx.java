package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayTargetConfiguration;

import java.io.IOException;
import java.util.Map;

/**
 * TEMPORARY SUPPLEMENT — carry the CLI's verbatim {@code target_configuration} JSON map.
 *
 * <p>Upstream has not released a model that can carry what the CLI sends: {@code gateway
 * create-gateway-target}/{@code update-gateway-target} accept an arbitrary {@code --target-configuration}
 * JSON object and the legacy {@code GatewayClient} posted that map verbatim. The generated
 * {@link CoreGatewayTargetConfiguration} is a fixed typed tree ({@code mcp_server}/{@code openapi}/
 * {@code inference}/...), so binding the user's map to it silently drops every key the model does not
 * declare. Because this change must go to test (转测) before upstream catches up, the raw map is carried
 * here temporarily and emitted unchanged.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the class extends the generated model, so
 * {@code CreateCoreGatewayTargetRequestBody.withTargetConfiguration(CoreGatewayTargetConfiguration)}
 * and the update body accept it as-is, and the generated request is serialized by the shared upstream
 * HcClient. The upstream mapper has no {@code USE_STATIC_TYPING}, so Jackson honours the
 * {@code @JsonSerialize} on the runtime subclass (asserted by {@code SupplementSerializationTest}). The
 * serializer writes the captured map directly, preserving every key, value and null exactly as the
 * legacy client sent it — no pre-filtering of the configuration map.</p>
 *
 * <p>DELETE THIS CLASS and bind straight to the generated {@link CoreGatewayTargetConfiguration} once
 * upstream can carry the verbatim configuration (or the CLI contract moves to the typed model).</p>
 */
@JsonSerialize(using = CoreGatewayTargetConfigurationEx.Serializer.class)
public class CoreGatewayTargetConfigurationEx extends CoreGatewayTargetConfiguration {

    private final Map<String, Object> raw;

    public CoreGatewayTargetConfigurationEx(Map<String, Object> raw) {
        this.raw = raw;
    }

    public Map<String, Object> getRaw() {
        return raw;
    }

    /** Emits the captured configuration map verbatim, exactly as the legacy client posted it. */
    public static class Serializer extends StdSerializer<CoreGatewayTargetConfigurationEx> {

        public Serializer() {
            super(CoreGatewayTargetConfigurationEx.class);
        }

        @Override
        public void serialize(CoreGatewayTargetConfigurationEx value, JsonGenerator gen,
                              SerializerProvider provider) throws IOException {
            gen.writeObject(value.getRaw());
        }
    }
}