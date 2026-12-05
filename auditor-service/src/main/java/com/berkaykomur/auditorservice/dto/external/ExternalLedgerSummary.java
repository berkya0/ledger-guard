package com.berkaykomur.auditorservice.dto.external;

import java.math.BigDecimal;
import java.util.UUID;

public record ExternalLedgerSummary(
        UUID accountId,
        BigDecimal expectedNetBalance
) {}