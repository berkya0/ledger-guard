package com.berkaykomur.accountservice.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record AccountResponse(
        UUID id,
        String ownerName,
        BigDecimal balance,
        Instant createdAt,
        Instant updatedAt,
        Long version
) {
}
