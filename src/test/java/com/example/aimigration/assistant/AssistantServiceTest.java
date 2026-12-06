package com.example.aimigration.assistant;

import com.example.aimigration.config.AssistantConfiguration;
import com.example.aimigration.order.OrderCatalog;
import com.example.aimigration.order.OrderTools;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the production ChatClient wiring (system prompt, memory advisor, auto-registered
 * ToolCallingAdvisor, schema validation) against a scripted model. No network, no keys.
 */
@SuppressWarnings("removal") // ChatMemory is deprecated for removal in Spring AI 3.0.0
class AssistantServiceTest {

    private static final String VALID_ASSESSMENT = """
            {"category":"DELIVERY","priority":"HIGH","summary":"Parcel is late",
             "suggestedReply":"We are checking with the carrier.","needsHuman":false}
            """;

    private final ScriptedChatModel model = new ScriptedChatModel();
    private final AssistantConfiguration configuration = new AssistantConfiguration();
    private final ChatMemory memory = configuration.chatMemory(new InMemoryChatMemoryRepository());
    private final ChatClient conversationClient =
            configuration.conversationChatClient(ChatClient.builder(model), memory);
    private final AssistantService service = new AssistantService(
            conversationClient,
            configuration.assessmentChatClient(ChatClient.builder(model)),
            new OrderTools(new OrderCatalog()),
            memory,
            Validation.buildDefaultValidatorFactory().getValidator());

    @Test
    void toolLoopRunsInsideChatClientAndMemoryKeepsTheFinalExchange() {
        model.thenToolCall("lookup_order", "{\"orderId\":\"ORD-1001\"}")
                .thenText("ORD-1001 has shipped with DHL.");

        var reply = service.chat("CUST-42", "conv-0001", "Where is ORD-1001?");

        assertThat(reply.answer()).isEqualTo("ORD-1001 has shipped with DHL.");
        assertThat(model.prompts()).hasSize(2);
        Message lastSent = last(model.prompts().get(1).getInstructions());
        assertThat(lastSent).isInstanceOf(ToolResponseMessage.class);
        assertThat(((ToolResponseMessage) lastSent).getResponses().getFirst().responseData())
                .contains("SHIPPED");

        // The memory advisor sits outside the tool loop (order HIGHEST_PRECEDENCE + 200):
        // it stores the user question and the final answer, not the tool round trip.
        assertThat(service.history("CUST-42", "conv-0001"))
                .extracting(AssistantService.HistoryEntry::role)
                .containsExactly("user", "assistant");
    }

    @Test
    void theNextTurnReplaysTheConversationForTheSameIdOnly() {
        model.thenText("Hello.").thenText("You said hello.");

        service.chat("CUST-42", "conv-0002", "Hello there");
        service.chat("CUST-42", "conv-0002", "What did I just say?");

        assertThat(model.prompts().get(1).getInstructions())
                .extracting(Message::getText)
                .contains("Hello there", "Hello.");
        assertThat(service.history("CUST-77", "conv-0002")).isEmpty();
    }

    @Test
    void aMemoryAdvisorWithoutAConversationIdFailsBeforeCallingTheModel() {
        assertThatThrownBy(() -> conversationClient.prompt().user("Hi").call().content())
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("conversationId cannot be null");
        assertThat(model.prompts()).isEmpty();
    }

    @Test
    void schemaValidationSendsTheErrorBackAndAcceptsTheCorrection() {
        model.thenText("{\"category\":\"LATE\"}").thenText(VALID_ASSESSMENT);

        IssueAssessment assessment = service.assess("My parcel is a week late");

        assertThat(assessment.category()).isEqualTo(IssueAssessment.Category.DELIVERY);
        assertThat(model.prompts()).hasSize(2);
        assertThat(model.prompts().get(1).getUserMessage().getText())
                .contains("Output JSON validation failed");
    }

    @Test
    void businessRulesRejectSchemaValidButUselessOutput() {
        model.thenText("""
                {"category":"OTHER","priority":"LOW","summary":"",
                 "suggestedReply":"","needsHuman":false}
                """);

        assertThatThrownBy(() -> service.assess("???"))
                .isInstanceOf(InvalidModelOutputException.class)
                .hasMessageContaining("summary");
    }

    private static Message last(List<Message> messages) {
        return messages.get(messages.size() - 1);
    }
}
