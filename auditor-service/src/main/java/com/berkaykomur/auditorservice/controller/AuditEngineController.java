package com.berkaykomur.auditorservice.controller;

import com.berkaykomur.auditorservice.dto.AuditTriggerResponse;
import com.berkaykomur.auditorservice.service.AuditEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/audits")
@RequiredArgsConstructor
public class AuditEngineController {

    private final AuditEngineService auditEngineService;

    @PostMapping("/run")
    public ResponseEntity<AuditTriggerResponse> triggerFullAudit() {
        auditEngineService.runScheduledAudit();
        return ResponseEntity.ok(new AuditTriggerResponse("Full consistency audit completed.", null));
    }

    @PostMapping("/accounts/{accountId}")
    public ResponseEntity<AuditTriggerResponse> triggerSingleAccountAudit(@PathVariable UUID accountId) {
        auditEngineService.auditSingleAccount(accountId);
        return ResponseEntity.ok(new AuditTriggerResponse("Account audit completed.", accountId));
    }
}