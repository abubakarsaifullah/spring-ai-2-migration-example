package com.example.aimigration.assistant;

import com.example.aimigration.order.OrderTools;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.api.MemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@SuppressWarnings("removal") // ChatMemory: deprecated in 2.1.0, removed in 3.0.0
@Service
public class AssistantService {

    public record ChatReply(String conversationId, String answer) {
    }

    public record HistoryEntry(String role, String text) {
    }

    private final ChatClient conversationClient;
    private final ChatClient assessmentClient;
    private final OrderTools orderTools;
    private final ChatMemory chatMemory;
    private final Validator validator;

    public AssistantService(
            @Qualifier("conversationChatClient") ChatClient conversationClient,
            @Qualifier("assessmentChatClient") ChatClient assessmentClient,
            OrderTools orderTools,
            ChatMemory chatMemory,
            Validator validator) {
        this.conversationClient = conversationClient;
        this.assessmentClient = assessmentClient;
        this.orderTools = orderTools;
        this.chatMemory = chatMemory;
        this.validator = validator;
    }

    public ChatReply chat(String customerId, String conversationId, String message) {
        String answer = conversationClient.prompt()
                .user(message)
                // Tools are attached to this request only. Since 2.0.1 nothing else can run.
                .tools(orderTools)
                // Trusted data for the tool, set by the application rather than the model.
                .toolContext(Map.of(OrderTools.CUSTOMER_ID, customerId))
                // Required since 2.0: there is no default conversation any more.
                .advisors(advisor -> advisor.param(MemoryAdvisor.CONVERSATION_ID,
                        memoryKey(customerId, conversationId)))
                .call()
                .content();

        if (answer == null || answer.isBlank()) {
            throw new InvalidModelOutputException("The model returned an empty answer");
        }
        return new ChatReply(conversationId, answer);
    }

    public IssueAssessment assess(String message) {
        IssueAssessment assessment = assessmentClient.prompt()
                .user(user -> user.text("Customer message:\n{message}").param("message", message))
                .call()
                // useProviderStructuredOutput(): send the schema as an API-level constraint.
                // validateSchema(): StructuredOutputValidationAdvisor re-asks with the error
                // when a response still breaks the schema, up to 3 times.
                .entity(IssueAssessment.class, spec -> spec.useProviderStructuredOutput().validateSchema());

        if (assessment == null) {
            throw new InvalidModelOutputException("The model returned no assessment");
        }

        Set<ConstraintViolation<IssueAssessment>> violations = validator.validate(assessment);
        if (!violations.isEmpty()) {
            String fields = violations.stream()
                    .map(violation -> violation.getPropertyPath().toString())
                    .sorted()
                    .collect(Collectors.joining(", "));
            throw new InvalidModelOutputException("The assessment failed validation on: " + fields);
        }
        return assessment;
    }

    public List<HistoryEntry> history(String customerId, String conversationId) {
        return chatMemory.get(memoryKey(customerId, conversationId)).stream()
                .map(message -> new HistoryEntry(message.getMessageType().getValue(), message.getText()))
                .toList();
    }

    public void forget(String customerId, String conversationId) {
        chatMemory.clear(memoryKey(customerId, conversationId));
    }

    /** Namespacing by customer stops one caller reading another caller's conversation. */
    static String memoryKey(String customerId, String conversationId) {
        return customerId + ":" + conversationId;
    }
}
