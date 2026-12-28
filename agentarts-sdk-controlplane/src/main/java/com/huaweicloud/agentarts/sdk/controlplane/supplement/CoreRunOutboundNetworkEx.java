package com.huaweicloud.agentarts.sdk.controlplane.supplement;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunOutboundNetwork;
import com.huaweicloud.sdk.agentarts.v1.model.CoreRunVpcConfig;

import java.io.IOException;

/**
 * TEMPORARY SUPPLEMENT — drop an unconfigured {@code vpc_config} from {@code network_config}.
 *
 * <p>Upstream has not fixed this yet: the CLI init template writes the placeholder
 * {@code network_config: {network_mode: PUBLIC, vpc_config: {vpc_id: null, subnet_id: null,
 * security_group_id: []}}}. Sending that block makes the service reject the create with
 * "子网ID不能为空". Because this change must go to test (转测) before upstream catches up, the
 * placeholder handling is supplied here temporarily: {@code vpc_config} is kept only when BOTH
 * {@code vpc_id} and {@code subnet_id} are non-blank; otherwise the block is omitted while
 * {@code network_mode} survives. This mirrors the Python SDK's
 * {@code _serialize_without_empty_vpc_config}.</p>
 *
 * <p>This still goes through {@code ControlPlaneClient}: the class extends the generated model, so
 * {@code CreateCoreRuntimeRequestBody.withNetworkConfig(CoreRunOutboundNetwork)} accepts it as-is,
 * and the generated client serializes it with the shared upstream HcClient. Update requests no
 * longer carry {@code network_config} (aligned with the upstream update definition). The upstream mapper
 * has no {@code USE_STATIC_TYPING}, so Jackson honours the {@code @JsonSerialize} on the runtime
 * subclass (asserted by {@code SupplementSerializationTest}). The serializer delegates to the
 * generated parent's own bean serializer for a sanitized copy, so a configured {@code vpc_config}
 * keeps exactly the generated wire format and the bound instance is never mutated.</p>
 *
 * <p>DELETE THIS CLASS and bind straight to the generated {@link CoreRunOutboundNetwork} once
 * upstream fixes the placeholder handling.</p>
 */
@JsonSerialize(using = CoreRunOutboundNetworkEx.Serializer.class)
public class CoreRunOutboundNetworkEx extends CoreRunOutboundNetwork {

    /**
     * Emits the generated parent's JSON minus a {@code vpc_config} the user never configured.
     * Delegates to the parent's bean serializer so kept blocks serialize exactly as upstream does.
     */
    public static class Serializer extends StdSerializer<CoreRunOutboundNetworkEx> {

        public Serializer() {
            super(CoreRunOutboundNetworkEx.class);
        }

        @Override
        public void serialize(CoreRunOutboundNetworkEx value, JsonGenerator gen,
                              SerializerProvider provider) throws IOException {
            CoreRunVpcConfig vpc = value.getVpcConfig();
            boolean keepVpc = vpc != null
                    && isConfigured(vpc.getVpcId())
                    && isConfigured(vpc.getSubnetId());
            CoreRunOutboundNetwork sanitized = new CoreRunOutboundNetwork()
                    .withNetworkMode(value.getNetworkMode())
                    .withVpcConfig(keepVpc ? vpc : null);
            provider.findValueSerializer(CoreRunOutboundNetwork.class)
                    .serialize(sanitized, gen, provider);
        }

        private static boolean isConfigured(String value) {
            return value != null && !value.isBlank();
        }
    }
}