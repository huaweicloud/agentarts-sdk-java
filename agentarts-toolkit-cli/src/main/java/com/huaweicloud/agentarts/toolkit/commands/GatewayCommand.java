package com.huaweicloud.agentarts.toolkit.commands;

import com.huaweicloud.agentarts.sdk.controlplane.ControlPlaneClient;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreGatewayCredentialProviderConfigurationEx;
import com.huaweicloud.agentarts.sdk.controlplane.supplement.CoreGatewayTargetConfigurationEx;
import com.huaweicloud.agentarts.sdk.gateway.GatewayClient;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayLogDeliveryConfigurationRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CoreGatewayOutboundNetworkConfiguration;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.CreateCoreGatewayTargetResponse;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.DeleteCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewayTargetsRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewayTargetsResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewaysRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ListCoreGatewaysResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.ShowCoreGatewayTargetResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayResponse;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetRequest;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetRequestBody;
import com.huaweicloud.sdk.agentarts.v1.model.UpdateCoreGatewayTargetResponse;
import com.huaweicloud.sdk.core.exception.ServiceResponseException;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;
import picocli.CommandLine.Parameters;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Gateway management subcommand group.
 *
 * <p>CLI command: manage gateways and targets. Each subcommand routes its management-plane call
 * through {@link ControlPlaneClient} (AK/SK read from the environment via {@code Constants}) on the
 * shared upstream HcClient, and prints the API result as JSON to stdout. Every operation calls the
 * generated {@code AgentArtsClient} invokers directly via
 * {@code ControlPlaneClient.invoke(String, SyncInvoker)}, so retry policy and failure logging apply.
 * The printed JSON follows the generated response models: keys the model does not declare are
 * dropped, key order is the model's declaration order, and the remaining wire differences
 * (empty-string vpc ids, and an undocumented list-item {@code description} not present in the API
 * contract) are not compensated. Arbitrary target/credential configuration maps ride on the
 * {@link CoreGatewayTargetConfigurationEx} / {@link CoreGatewayCredentialProviderConfigurationEx}
 * supplements because the generated configuration models are typed trees that drop unknown user
 * keys (those keys are therefore also absent from a printed target response).</p>
 */
@Command(
    name = "gateway",
    mixinStandardHelpOptions = true,
    description = "Gateway management",
    subcommands = {
        GatewayCommand.CreateGateway.class,
        GatewayCommand.UpdateGateway.class,
        GatewayCommand.DeleteGateway.class,
        GatewayCommand.GetGateway.class,
        GatewayCommand.ListGateways.class,
        GatewayCommand.CreateTarget.class,
        GatewayCommand.UpdateTarget.class,
        GatewayCommand.DeleteTarget.class,
        GatewayCommand.GetTarget.class,
        GatewayCommand.ListTargets.class
    }
)
public class GatewayCommand implements Runnable {
    @Override
    public void run() {
        System.out.println("Use 'agentarts gateway --help' for available subcommands.");
    }

    private static String randomName(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }

    private static UUID toUuid(String value) {
        return UUID.fromString(value);
    }

    /**
     * Reuse the legacy prerequisite verbatim. Creating the IAM agency is an IAM v5 call, not an
     * AgentArts management-plane call, so it is outside the migration and must keep the
     * BasicCredentials-based flow that the IAM v5 agency API requires.
     */
    private static String ensureAgency(boolean skipSsl) {
        try (GatewayClient legacy = new GatewayClient(!skipSsl)) {
            return legacy.ensureIamAgency();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to ensure IAM agency", e);
        }
    }

    @Command(name = "create-gateway", aliases = {"create"}, mixinStandardHelpOptions = true, description = "Create a gateway")
    static class CreateGateway implements Runnable {
        @Option(names = {"-n", "--name"}, description = "Gateway name") String name;
        @Option(names = {"-d", "--description"}, description = "Gateway description") String description;
        @Option(names = "--protocol-type", description = "Protocol type", defaultValue = "mcp") String protocolType;
        @Option(names = "--authorizer-type", description = "Authorizer type", defaultValue = "iam") String authorizerType;
        @Option(names = "--agency-name", description = "Agency name") String agencyName;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                String resolvedName = name != null ? name : randomName("gateway-");
                String protocol = protocolType != null ? protocolType : "mcp";
                String authorizer = authorizerType != null ? authorizerType : "iam";
                String resolvedAgency = agencyName != null ? agencyName : ensureAgency(skipSsl);
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                CreateCoreGatewayRequestBody body = new CreateCoreGatewayRequestBody()
                        .withName(resolvedName)
                        .withDescription(description)
                        .withProtocolType(CreateCoreGatewayRequestBody.ProtocolTypeEnum.fromValue(protocol))
                        .withAuthorizerType(CreateCoreGatewayRequestBody.AuthorizerTypeEnum.fromValue(authorizer))
                        .withAgencyName(resolvedAgency)
                        .withLogDeliveryConfiguration(
                                new CoreGatewayLogDeliveryConfigurationRequestBody().withEnabled(false))
                        .withOutboundNetworkConfiguration(new CoreGatewayOutboundNetworkConfiguration()
                                .withNetworkMode(CoreGatewayOutboundNetworkConfiguration.NetworkModeEnum.fromValue("public")));
                CreateCoreGatewayResponse response = control.invoke("CreateCoreGateway",
                        control.getSyncClient().createCoreGatewayInvoker(
                                new CreateCoreGatewayRequest().withBody(body)));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error creating gateway (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error creating gateway: " + e.getMessage());
            }
        }
    }

    @Command(name = "update-gateway", aliases = {"update"}, mixinStandardHelpOptions = true, description = "Update a gateway")
    static class UpdateGateway implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Option(names = {"-d", "--description"}) String description;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                if (description == null) {
                    throw new IllegalArgumentException("At least one gateway field must be provided for update");
                }
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                UpdateCoreGatewayRequestBody body = new UpdateCoreGatewayRequestBody()
                        .withDescription(description);
                UpdateCoreGatewayResponse response = control.invoke("UpdateCoreGateway",
                        control.getSyncClient().updateCoreGatewayInvoker(
                                new UpdateCoreGatewayRequest().withGatewayId(toUuid(gatewayId)).withBody(body)));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error updating gateway (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error updating gateway: " + e.getMessage());
            }
        }
    }

    @Command(name = "delete-gateway", aliases = {"delete"}, mixinStandardHelpOptions = true, description = "Delete a gateway")
    static class DeleteGateway implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Option(names = {"-f", "--force"}, description = "Delete without confirmation") boolean force;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            if (!CliSupport.confirmDestructiveAction("delete gateway '" + gatewayId + "'", force)) {
                return;
            }
            try {
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                // The service returns an empty body on delete (verified live); the generated response
                // declares no fields, so the success line is the whole output.
                control.invoke("DeleteCoreGateway", control.getSyncClient().deleteCoreGatewayInvoker(
                        new DeleteCoreGatewayRequest().withGatewayId(toUuid(gatewayId))));
                System.out.println("Gateway deleted successfully: " + gatewayId);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error deleting gateway (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error deleting gateway: " + e.getMessage());
            }
        }
    }

    @Command(name = "get-gateway", aliases = {"get"}, mixinStandardHelpOptions = true, description = "Get gateway details")
    static class GetGateway implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                ShowCoreGatewayResponse response = control.invoke("ShowCoreGateway",
                        control.getSyncClient().showCoreGatewayInvoker(
                                new ShowCoreGatewayRequest().withGatewayId(toUuid(gatewayId))));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error getting gateway (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error getting gateway: " + e.getMessage());
            }
        }
    }

    @Command(name = "list-gateways", aliases = {"list"}, mixinStandardHelpOptions = true, description = "List gateways")
    static class ListGateways implements Runnable {
        @Option(names = "--name") String name;
        @Option(names = "--status") String status;
        @Option(names = "--gateway-id") String gatewayId;
        @Option(names = "--limit") Integer limit;
        @Option(names = "--offset") Integer offset;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                ListCoreGatewaysRequest request = new ListCoreGatewaysRequest()
                        .withName(name)
                        .withLimit(limit)
                        .withOffset(offset);
                if (status != null) {
                    request.withStatus(ListCoreGatewaysRequest.StatusEnum.fromValue(status));
                }
                if (gatewayId != null) {
                    request.withGatewayId(toUuid(gatewayId));
                }
                ListCoreGatewaysResponse response = control.invoke("ListCoreGateways",
                        control.getSyncClient().listCoreGatewaysInvoker(request));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error listing gateways (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error listing gateways: " + e.getMessage());
            }
        }
    }

    @Command(name = "create-gateway-target", aliases = {"create-target"}, mixinStandardHelpOptions = true, description = "Create a gateway target")
    static class CreateTarget implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Option(names = {"-n", "--name"}) String name;
        @Option(names = {"-d", "--description"}) String description;
        @Option(names = "--target-configuration", required = true) String targetConfig;
        @Option(names = "--credential-provider-configuration") String credProviderConfig;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            Map<String, Object> targetConfigMap = CliSupport.parseJsonMap(targetConfig, "target-configuration");
            Map<String, Object> credConfigMap = CliSupport.parseJsonMap(credProviderConfig, "credential-provider-configuration");
            try {
                Map<String, Object> credConfig = credConfigMap != null
                        ? credConfigMap : Map.of("credential_provider_type", "none");
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                CreateCoreGatewayTargetRequestBody body = new CreateCoreGatewayTargetRequestBody()
                        .withName(name != null ? name : randomName("target-"))
                        .withDescription(description)
                        .withTargetConfiguration(targetConfigMap != null
                                ? new CoreGatewayTargetConfigurationEx(targetConfigMap) : null)
                        .withCredentialProviderConfiguration(
                                new CoreGatewayCredentialProviderConfigurationEx(credConfig));
                CreateCoreGatewayTargetResponse response = control.invoke("CreateCoreGatewayTarget",
                        control.getSyncClient().createCoreGatewayTargetInvoker(
                                new CreateCoreGatewayTargetRequest().withGatewayId(toUuid(gatewayId)).withBody(body)));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error creating gateway target (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error creating gateway target: " + e.getMessage());
            }
        }
    }

    @Command(name = "update-gateway-target", aliases = {"update-target"}, mixinStandardHelpOptions = true, description = "Update a gateway target")
    static class UpdateTarget implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Parameters(index = "1", description = "Target ID") String targetId;
        @Option(names = {"-n", "--name"}) String name;
        @Option(names = {"-d", "--description"}) String description;
        @Option(names = "--target-configuration") String targetConfig;
        @Option(names = "--credential-provider-configuration") String credProviderConfig;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            Map<String, Object> targetConfigMap = CliSupport.parseJsonMap(targetConfig, "target-configuration");
            Map<String, Object> credConfigMap = CliSupport.parseJsonMap(credProviderConfig, "credential-provider-configuration");
            try {
                if (name == null && description == null && targetConfigMap == null && credConfigMap == null) {
                    throw new IllegalArgumentException("At least one gateway target field must be provided for update");
                }
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                UpdateCoreGatewayTargetRequestBody body = new UpdateCoreGatewayTargetRequestBody()
                        .withName(name)
                        .withDescription(description)
                        .withTargetConfiguration(targetConfigMap != null
                                ? new CoreGatewayTargetConfigurationEx(targetConfigMap) : null)
                        .withCredentialProviderConfiguration(credConfigMap != null
                                ? new CoreGatewayCredentialProviderConfigurationEx(credConfigMap) : null);
                UpdateCoreGatewayTargetResponse response = control.invoke("UpdateCoreGatewayTarget",
                        control.getSyncClient().updateCoreGatewayTargetInvoker(
                                new UpdateCoreGatewayTargetRequest().withGatewayId(toUuid(gatewayId))
                                        .withTargetId(toUuid(targetId)).withBody(body)));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error updating gateway target (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error updating gateway target: " + e.getMessage());
            }
        }
    }

    @Command(name = "delete-gateway-target", aliases = {"delete-target"}, mixinStandardHelpOptions = true, description = "Delete a gateway target")
    static class DeleteTarget implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Parameters(index = "1", description = "Target ID") String targetId;
        @Option(names = {"-f", "--force"}, description = "Delete without confirmation") boolean force;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            if (!CliSupport.confirmDestructiveAction("delete gateway target '" + targetId + "'", force)) {
                return;
            }
            try {
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                // The service returns an empty body on delete (verified live).
                control.invoke("DeleteCoreGatewayTarget", control.getSyncClient().deleteCoreGatewayTargetInvoker(
                        new DeleteCoreGatewayTargetRequest().withGatewayId(toUuid(gatewayId))
                                .withTargetId(toUuid(targetId))));
                System.out.println("Target deleted successfully: " + targetId);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error deleting gateway target (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error deleting gateway target: " + e.getMessage());
            }
        }
    }

    @Command(name = "get-gateway-target", aliases = {"get-target"}, mixinStandardHelpOptions = true, description = "Get gateway target details")
    static class GetTarget implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Parameters(index = "1", description = "Target ID") String targetId;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                ShowCoreGatewayTargetResponse response = control.invoke("ShowCoreGatewayTarget",
                        control.getSyncClient().showCoreGatewayTargetInvoker(
                                new ShowCoreGatewayTargetRequest().withGatewayId(toUuid(gatewayId))
                                        .withTargetId(toUuid(targetId))));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error getting gateway target (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error getting gateway target: " + e.getMessage());
            }
        }
    }

    @Command(name = "list-gateway-targets", aliases = {"list-targets"}, mixinStandardHelpOptions = true, description = "List gateway targets")
    static class ListTargets implements Runnable {
        @Parameters(index = "0", description = "Gateway ID") String gatewayId;
        @Option(names = "--limit") Integer limit;
        @Option(names = "--offset") Integer offset;
        @Option(names = {"-k", "--skip-ssl-verification"}) boolean skipSsl;

        @Override public void run() {
            try {
                ControlPlaneClient control = new ControlPlaneClient(null, skipSsl);
                ListCoreGatewayTargetsResponse response = control.invoke("ListCoreGatewayTargets",
                        control.getSyncClient().listCoreGatewayTargetsInvoker(
                                new ListCoreGatewayTargetsRequest().withGatewayId(toUuid(gatewayId))
                                        .withLimit(limit).withOffset(offset)));
                CliSupport.printUpstreamJson(response);
            } catch (ServiceResponseException e) {
                CliSupport.fail("Error listing gateway targets (HTTP "
                        + e.getHttpStatusCode() + "): " + e.getMessage());
            } catch (Exception e) {
                if (e instanceof CliSupport.CliFailure) throw (CliSupport.CliFailure) e;
                CliSupport.fail("Error listing gateway targets: " + e.getMessage());
            }
        }
    }
}
