package com.thanh.foodorder.feature.ai.dto;

import java.math.BigDecimal;

/**
 * Compact product view returned by Spring AI tools for LLM reasoning.
 */
public record ProductToolItem(
        Long id,
        String name,
        BigDecimal price,
        String category,
        int sold,
        String description) {
}
