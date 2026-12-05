package com.berkaykomur.auditorservice.dto.external;

import java.math.BigDecimal;
import java.util.UUID;

public record ExternalAccount(
        UUID id,
        String ownerName,
        BigDecimal balance,
        Long version
) {}