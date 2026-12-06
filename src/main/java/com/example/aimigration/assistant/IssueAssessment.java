package com.example.aimigration.assistant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Structured output. The JSON schema sent to the model is generated from this record;
 * the Jakarta constraints are checked in Java after conversion, because a schema-valid
 * answer can still be useless (an empty summary, a 5,000-character reply).
 */
public record IssueAssessment(
        @NotNull Category category,
        @NotNull Priority priority,
        @NotBlank @Size(max = 280) String summary,
        @NotBlank @Size(max = 600) String suggestedReply,
        boolean needsHuman) {

    public enum Category {
        DELIVERY, PAYMENT, RETURN, ACCOUNT, OTHER
    }

    public enum Priority {
        LOW, NORMAL, HIGH
    }
}
