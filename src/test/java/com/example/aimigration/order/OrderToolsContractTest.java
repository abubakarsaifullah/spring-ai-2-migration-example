package com.example.aimigration.order;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins what the model actually receives: the tool name, its description, and the JSON
 * schema Spring AI generates. A framework upgrade that changes any of these fails here,
 * not in production.
 */
class OrderToolsContractTest {

    private final OrderTools tools = new OrderTools(new OrderCatalog());
    private final ToolCallback callback = ToolCallbacks.from(tools)[0];

    @Test
    void publishesAStableToolDefinition() {
        assertThat(ToolCallbacks.from(tools)).hasSize(1);
        assertThat(callback.getToolDefinition().name()).isEqualTo("lookup_order");
        assertThat(callback.getToolDefinition().description()).contains("current customer");

        JsonNode schema = JsonMapper.shared().readTree(callback.getToolDefinition().inputSchema());
        assertThat(schema.path("type").asString()).isEqualTo("object");
        // ToolContext is injected by Spring AI and must never appear in the schema.
        assertThat(schema.path("properties").propertyNames()).containsExactly("orderId");
        assertThat(schema.path("required").values()).extracting(JsonNode::asString)
                .containsExactly("orderId");
    }

    @Test
    void returnsTheOrderOnlyToItsOwner() {
        String own = callback.call("{\"orderId\":\"ord-1001\"}", context("CUST-42"));
        String foreign = callback.call("{\"orderId\":\"ORD-2001\"}", context("CUST-42"));

        assertThat(own).contains("\"result\":\"FOUND\"").contains("SHIPPED");
        assertThat(foreign).contains("\"result\":\"NOT_FOUND\"").doesNotContain("DELIVERED");
    }

    @Test
    void rejectsMalformedIdentifiersWithoutTouchingTheCatalog() {
        OrderLookup lookup = tools.lookupOrder("1001; DROP TABLE orders", context("CUST-42"));

        assertThat(lookup.result()).isEqualTo("INVALID_ID");
        assertThat(lookup.status()).isNull();
    }

    @Test
    void failsLoudlyWhenTheApplicationForgetsTheCustomer() {
        assertThatThrownBy(() -> tools.lookupOrder("ORD-1001", new ToolContext(Map.of())))
                .isInstanceOf(IllegalStateException.class);
    }

    private static ToolContext context(String customerId) {
        return new ToolContext(Map.of(OrderTools.CUSTOMER_ID, customerId));
    }
}
