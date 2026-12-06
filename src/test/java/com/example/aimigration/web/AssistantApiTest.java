package com.example.aimigration.web;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole application with the real OpenAI auto-configuration, pointed at a fake
 * Chat Completions endpoint. If an upgrade breaks bean wiring, the provider switch,
 * the tool loop, or the request JSON, this test fails.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AssistantApiTest {

    private static final FakeOpenAiServer OPENAI = FakeOpenAiServer.start();

    @DynamicPropertySource
    static void openAi(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.openai.base-url", OPENAI::baseUrl);
        registry.add("spring.ai.openai.api-key", () -> "test-key");
    }

    @AfterAll
    static void stopServer() {
        OPENAI.close();
    }

    @Autowired
    private MockMvc mvc;

    @BeforeEach
    void resetServer() {
        OPENAI.reset();
    }

    @Test
    void answersAnOrderQuestionThroughTheToolLoop() throws Exception {
        OPENAI.replyWithToolCall("lookup_order", "{\"orderId\":\"ORD-1001\"}");
        OPENAI.replyWithText("ORD-1001 has shipped with DHL.");

        mvc.perform(post("/api/conversations/conv-0001/messages")
                        .header("X-Customer-Id", "CUST-42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Where is ORD-1001?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value("conv-0001"))
                .andExpect(jsonPath("$.answer").value("ORD-1001 has shipped with DHL."));

        assertThat(OPENAI.requests()).hasSize(2);
        assertThat(OPENAI.requests().get(0)).contains("\"lookup_order\"").doesNotContain("CUST-42");
        assertThat(OPENAI.requests().get(1)).contains("\"role\":\"tool\"").contains("SHIPPED");

        mvc.perform(get("/api/conversations/conv-0001/messages").header("X-Customer-Id", "CUST-42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].role").value("user"))
                .andExpect(jsonPath("$[1].role").value("assistant"));
    }

    @Test
    void returnsAValidatedStructuredAssessment() throws Exception {
        OPENAI.replyWithText("""
                {"category":"DELIVERY","priority":"HIGH","summary":"Parcel is late",
                 "suggestedReply":"We are checking with the carrier.","needsHuman":false}""");

        mvc.perform(post("/api/assessments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"My parcel is a week late\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("DELIVERY"))
                .andExpect(jsonPath("$.needsHuman").value(false));

        // The assessment client has no tools and no memory advisor.
        assertThat(OPENAI.requests()).hasSize(1);
        assertThat(OPENAI.requests().getFirst())
                .contains("json_schema")
                .doesNotContain("lookup_order");
    }

    @Test
    void rejectsInvalidInputBeforeAnyModelCall() throws Exception {
        mvc.perform(post("/api/conversations/conv-0001/messages")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Where is ORD-1001?\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/conversations/x/messages")
                        .header("X-Customer-Id", "CUST-42")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"Where is ORD-1001?\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/assessments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"\"}"))
                .andExpect(status().isBadRequest());

        assertThat(OPENAI.requests()).isEmpty();
    }
}
