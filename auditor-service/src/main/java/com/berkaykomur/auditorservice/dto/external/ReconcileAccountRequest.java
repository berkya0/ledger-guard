package com.berkaykomur.auditorservice.dto.external;

import java.math.BigDecimal;

public record ReconcileAccountRequest(
        BigDecimal expectedBalance,
        Long expectedVersion,
        String repairKey
) {}