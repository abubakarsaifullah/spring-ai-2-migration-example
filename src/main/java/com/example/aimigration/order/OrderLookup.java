package com.example.aimigration.order;

import java.time.LocalDate;

/**
 * The tool result the model sees. It never contains the customer id, and an order
 * owned by another customer is reported exactly like an order that does not exist.
 */
public record OrderLookup(
        String orderId,
        String result,
        String status,
        String carrier,
        LocalDate estimatedDelivery) {

    static OrderLookup found(OrderCatalog.Order order) {
        return new OrderLookup(order.orderId(), "FOUND", order.status(), order.carrier(),
                order.estimatedDelivery());
    }

    static OrderLookup notFound(String orderId) {
        return new OrderLookup(orderId, "NOT_FOUND", null, null, null);
    }

    static OrderLookup invalidId(String orderId) {
        return new OrderLookup(orderId, "INVALID_ID", null, null, null);
    }
}
