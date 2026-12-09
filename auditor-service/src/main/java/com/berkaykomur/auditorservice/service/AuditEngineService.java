package com.berkaykomur.auditorservice.service;

import com.berkaykomur.auditorservice.client.ExternalServiceClient;
import com.berkaykomur.auditorservice.dto.external.ExternalAccount;
import com.berkaykomur.auditorservice.dto.external.ExternalLedgerSummary;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditEngineService {

    private final ExternalServiceClient externalServiceClient;
    private final AuditRepairService auditRepairService;

    @Value("${auditor.grace-period-ms}")
    private long gracePeriodMs;

    @Scheduled(fixedDelayString = "${auditor.scan-interval-ms}")
    public void runScheduledAudit() {
        log.info("Starting scheduled consistency audit...");
        List<ExternalAccount> accounts = externalServiceClient.getAllAccounts();
        for (ExternalAccount account : accounts) {
            auditSingleAccount(account);
        }
    }

    public void auditSingleAccount(UUID accountId) {
        ExternalAccount firstAccount = externalServiceClient.getAccount(accountId);
        auditSingleAccount(firstAccount);
    }

    public void auditSingleAccount(ExternalAccount firstAccount) {
        UUID accountId = firstAccount.id();
        ExternalLedgerSummary firstLedger = externalServiceClient.getLedgerSummary(accountId);

        if (isConsistent(firstAccount.balance(), firstLedger.expectedNetBalance())) {
            return;
        }

        log.warn("Initial discrepancy detected for accountId={}. Waiting {} ms grace period...",
                accountId, gracePeriodMs);
        sleepGracePeriod();

        ExternalAccount confirmedAccount = externalServiceClient.getAccount(accountId);
        ExternalLedgerSummary confirmedLedger = externalServiceClient.getLedgerSummary(accountId);

        if (isConsistent(confirmedAccount.balance(), confirmedLedger.expectedNetBalance())) {
            log.info("Discrepancy resolved naturally within grace period for accountId={}", accountId);
            return;
        }

        auditRepairService.handleDiscrepancy(confirmedAccount, confirmedLedger);
    }

    private boolean isConsistent(BigDecimal accountBalance, BigDecimal ledgerBalance) {
        return accountBalance != null && ledgerBalance != null
                && accountBalance.compareTo(ledgerBalance) == 0;
    }

    private void sleepGracePeriod() {
        try {
            Thread.sleep(gracePeriodMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}