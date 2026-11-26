package com.healthdekho.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.bedrock.converse.BedrockChatOptions;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.bedrockruntime.model.*;

/** Exercises the Spring AI Bedrock Converse adapter against a stubbed AWS client: no network, no credentials. */
class BedrockAdapterTest {
    private BedrockRuntimeClient stub(String reply) {
        var client = mock(BedrockRuntimeClient.class);
        when(client.converse(any(ConverseRequest.class))).thenReturn(ConverseResponse.builder()
                .output(ConverseOutput.builder().message(Message.builder().role(ConversationRole.ASSISTANT)
                        .content(ContentBlock.fromText(reply)).build()).build())
                .stopReason(StopReason.END_TURN)
                .usage(TokenUsage.builder().inputTokens(10).outputTokens(5).totalTokens(15).build()).build());
        return client;
    }

    private RecommendationModel model(BedrockRuntimeClient client) {
        var chat = BedrockProxyChatModel.builder().bedrockRuntimeClient(client)
                .defaultOptions(BedrockChatOptions.builder().model("test.model-v1").maxTokens(321).temperature(0.0).build())
                .build();
        return RecommendationProvider.adapt(chat);
    }

    @Test void sendsConverseRequestWithConfiguredModelLimitsAndOnlyTheSafeContext() {
        var client = stub("{\"items\":[]}");
        assertThat(model(client).rank("{\"candidates\":[]}")).isEqualTo("{\"items\":[]}");
        var captured = ArgumentCaptor.forClass(ConverseRequest.class);
        verify(client).converse(captured.capture());
        var request = captured.getValue();
        assertThat(request.modelId()).isEqualTo("test.model-v1");
        assertThat(request.inferenceConfig().maxTokens()).isEqualTo(321);
        assertThat(request.inferenceConfig().temperature()).isEqualTo(0.0f);
        assertThat(request.system().get(0).text()).isEqualTo(RecommendationProvider.INSTRUCTIONS);
        assertThat(request.messages()).hasSize(1);
        assertThat(request.messages().get(0).content().get(0).text()).isEqualTo("{\"candidates\":[]}");
    }

    @Test void removesMarkdownFenceButLeavesStrictValidationToTheCaller() {
        var fenced = "```json\n{\"items\":[]}\n```";
        assertThat(model(stub(fenced)).rank("{}")).isEqualTo("{\"items\":[]}");
    }

    @Test void awsFailuresSurfaceAsRuntimeExceptionsSoTheServiceCanReturnUnavailable() {
        var client = mock(BedrockRuntimeClient.class);
        when(client.converse(any(ConverseRequest.class))).thenThrow(ThrottlingException.builder().message("slow down").build());
        var model = model(client);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> model.rank("{}")).isInstanceOf(RuntimeException.class);
    }

    @Test void unconfiguredProviderFailsClosed() {
        var unconfigured = new RecommendationProvider().recommendationModel("", "", 600);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> unconfigured.rank("{}")).isInstanceOf(IllegalStateException.class);
    }
}
