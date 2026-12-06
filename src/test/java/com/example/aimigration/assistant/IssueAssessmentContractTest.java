package com.example.aimigration.assistant;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.ai.converter.BeanOutputConverter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring AI 2.0 moved BeanOutputConverter onto JsonSchemaGenerator, which changed which
 * properties are "required". This test makes that contract explicit.
 */
class IssueAssessmentContractTest {

    private final BeanOutputConverter<IssueAssessment> converter = new BeanOutputConverter<>(IssueAssessment.class);
    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void schemaRequiresEveryFieldAndListsTheAllowedValues() {
        JsonNode schema = JsonMapper.shared().readTree(converter.getJsonSchema());

        assertThat(schema.path("required").values()).extracting(JsonNode::asString)
                .containsExactlyInAnyOrder("category", "priority", "summary", "suggestedReply", "needsHuman");
        assertThat(schema.path("properties").path("category").path("enum").values())
                .extracting(JsonNode::asString)
                .containsExactly("DELIVERY", "PAYMENT", "RETURN", "ACCOUNT", "OTHER");
    }

    @Test
    void convertsAWellFormedAnswer() {
        IssueAssessment assessment = converter.convert("""
                {"category":"DELIVERY","priority":"HIGH","summary":"Parcel is late",
                 "suggestedReply":"We are checking with the carrier.","needsHuman":false}
                """);

        assertThat(assessment.category()).isEqualTo(IssueAssessment.Category.DELIVERY);
        assertThat(validator.validate(assessment)).isEmpty();
    }

    @Test
    void schemaValidOutputCanStillFailBusinessValidation() {
        IssueAssessment assessment = new IssueAssessment(IssueAssessment.Category.OTHER,
                IssueAssessment.Priority.LOW, " ", "x".repeat(601), true);

        assertThat(validator.validate(assessment))
                .extracting(violation -> violation.getPropertyPath().toString())
                .containsExactlyInAnyOrder("summary", "suggestedReply");
    }
}
