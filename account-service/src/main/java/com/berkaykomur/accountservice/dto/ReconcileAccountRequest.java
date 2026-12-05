package com.berkaykomur.accountservice.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ReconcileAccountRequest(
        @NotNull(message = "Expected balance is required")
        @DecimalMin(value = "0.0000", message = "Expected balance cannot be negative")
        BigDecimal expectedBalance,

        @NotNull(message = "Expected version is required")
        Long expectedVersion,

        @NotBlank(message = "Repair key is required")
        String repairKey
) {}