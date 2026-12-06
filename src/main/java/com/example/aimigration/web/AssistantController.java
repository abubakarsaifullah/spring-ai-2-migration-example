package com.example.aimigration.web;

import com.example.aimigration.assistant.AssistantService;
import com.example.aimigration.assistant.AssistantService.ChatReply;
import com.example.aimigration.assistant.AssistantService.HistoryEntry;
import com.example.aimigration.assistant.IssueAssessment;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class AssistantController {

    /** Stand-in for the authenticated principal. In production, read it from the security context. */
    static final String CUSTOMER_HEADER = "X-Customer-Id";
    static final String CUSTOMER_ID = "CUST-\\d{1,8}";
    static final String CONVERSATION_ID = "[A-Za-z0-9-]{8,64}";

    public record ChatRequest(@NotBlank @Size(max = 2000) String message) {
    }

    public record AssessmentRequest(@NotBlank @Size(max = 4000) String message) {
    }

    private final AssistantService assistant;

    public AssistantController(AssistantService assistant) {
        this.assistant = assistant;
    }

    @PostMapping("/conversations/{conversationId}/messages")
    ChatReply chat(
            @RequestHeader(CUSTOMER_HEADER) @Pattern(regexp = CUSTOMER_ID) String customerId,
            @PathVariable @Pattern(regexp = CONVERSATION_ID) String conversationId,
            @Valid @RequestBody ChatRequest request) {
        return assistant.chat(customerId, conversationId, request.message());
    }

    @GetMapping("/conversations/{conversationId}/messages")
    List<HistoryEntry> history(
            @RequestHeader(CUSTOMER_HEADER) @Pattern(regexp = CUSTOMER_ID) String customerId,
            @PathVariable @Pattern(regexp = CONVERSATION_ID) String conversationId) {
        return assistant.history(customerId, conversationId);
    }

    @DeleteMapping("/conversations/{conversationId}")
    ResponseEntity<Void> forget(
            @RequestHeader(CUSTOMER_HEADER) @Pattern(regexp = CUSTOMER_ID) String customerId,
            @PathVariable @Pattern(regexp = CONVERSATION_ID) String conversationId) {
        assistant.forget(customerId, conversationId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/assessments")
    IssueAssessment assess(@Valid @RequestBody AssessmentRequest request) {
        return assistant.assess(request.message());
    }
}
