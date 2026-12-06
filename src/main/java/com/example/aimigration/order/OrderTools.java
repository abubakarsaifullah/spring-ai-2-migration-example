package com.example.aimigration.order;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.regex.Pattern;

@Component
public class OrderTools {

    /** Tool-context key. The application sets it; the model never sees or chooses it. */
    public static final String CUSTOMER_ID = "customerId";

    private static final Pattern ORDER_ID = Pattern.compile("ORD-\\d{4}");

    private final OrderCatalog catalog;

    public OrderTools(OrderCatalog catalog) {
        this.catalog = catalog;
    }

    @Tool(name = "lookup_order",
            description = "Look up the delivery status of one order that belongs to the current customer")
    public OrderLookup lookupOrder(
            @ToolParam(description = "Order identifier, for example ORD-1001") String orderId,
            ToolContext toolContext) {

        Object customerId = toolContext.getContext().get(CUSTOMER_ID);
        if (!(customerId instanceof String owner) || owner.isBlank()) {
            // A programming error, not something the model should be told about.
            throw new IllegalStateException("The customer id is missing from the tool context");
        }

        String normalised = orderId == null ? "" : orderId.strip().toUpperCase(Locale.ROOT);
        if (!ORDER_ID.matcher(normalised).matches()) {
            return OrderLookup.invalidId(normalised);
        }

        return catalog.findById(normalised)
                .filter(order -> order.customerId().equals(owner))
                .map(OrderLookup::found)
                .orElseGet(() -> OrderLookup.notFound(normalised));
    }
}
