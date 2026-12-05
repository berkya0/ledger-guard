package com.berkaykomur.auditorservice.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AuditTriggerResponse(
        String message,
        UUID accountId
) {}