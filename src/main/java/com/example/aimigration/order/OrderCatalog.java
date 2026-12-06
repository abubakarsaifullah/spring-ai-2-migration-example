package com.example.aimigration.order;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/**
 * Deterministic in-memory orders so the example runs without a database.
 * Replace with a repository that enforces tenant and customer ownership.
 */
@Component
public class OrderCatalog {

    public record Order(
            String orderId,
            String customerId,
            String status,
            String carrier,
            LocalDate estimatedDelivery) {
    }

    private final Map<String, Order> orders = Map.of(
            "ORD-1001", new Order("ORD-1001", "CUST-42", "SHIPPED", "DHL", LocalDate.of(2026, 12, 3)),
            "ORD-1002", new Order("ORD-1002", "CUST-42", "PROCESSING", "UPS", LocalDate.of(2026, 12, 8)),
            "ORD-2001", new Order("ORD-2001", "CUST-77", "DELIVERED", "DPD", LocalDate.of(2026, 11, 27)));

    public Optional<Order> findById(String orderId) {
        return Optional.ofNullable(orders.get(orderId));
    }
}
