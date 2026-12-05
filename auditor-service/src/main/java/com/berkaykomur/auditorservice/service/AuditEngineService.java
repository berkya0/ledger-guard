package com.berkaykomur.auditorservice.service;

import com.berkaykomur.auditorservice.dto.external.ExternalAccount;
import com.berkaykomur.auditorservice.dto.external.ExternalLedgerSummary;
import com.berkaykomur.auditorservice.dto.external.PageResponse;
import com.berkaykomur.auditorservice.dto.external.ReconcileAccountRequest;
import com.berkaykomur.auditorservice.entity.Incident;
import com.berkaykomur.auditorservice.entity.RepairRecord;
import com.berkaykomur.auditorservice.entity.enums.IncidentStatus;
import com.berkaykomur.auditorservice.entity.enums.IncidentType;
import com.berkaykomur.auditorservice.entity.enums.RepairResult;
import com.berkaykomur.auditorservice.repository.IncidentRepository;
import com.berkaykomur.auditorservice.repository.RepairRecordRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditEngineService {

    // TODO: Bu sınıfı daha iyi bir şekilde yeniden düzenlemek gerekiyor.
    private final RestClient accountRestClient;
    private final RestClient transferRestClient;
    private final IncidentRepository incidentRepository;
    private final RepairRecordRepository repairRecordRepository;

    @Value("${auditor.grace-period-ms}")
    private long gracePeriodMs;

    @Value("${auditor.auto-repair-limit}")
    private BigDecimal autoRepairLimit;

    @Scheduled(fixedDelayString = "${auditor.scan-interval-ms}")
    public void runScheduledAudit() {
        //çok fazla hesabın olması durumunda bu işlemi paralel olarak yapmak daha iyi olabilir.
        // Ancak şimdilik basit bir şekilde tek thread ile çalıştırıyoruz.
        log.info("Starting scheduled consistency audit...");
        List<ExternalAccount> accounts = fetchAllAccounts();
        for (ExternalAccount account : accounts) {
            auditSingleAccount(account);
        }
    }

    public void auditSingleAccount(UUID accountId) {
        ExternalAccount firstAccount = fetchAccount(accountId);
        auditSingleAccount(firstAccount);
    }

    public void auditSingleAccount(ExternalAccount firstAccount) {
        UUID accountId = firstAccount.id();
        ExternalLedgerSummary firstLedger = fetchLedgerSummary(accountId);

        if (isConsistent(firstAccount.balance(), firstLedger.expectedNetBalance())) {
            return;
        }

        log.warn("Initial discrepancy detected for accountId={}. Waiting {} ms grace period...",
                accountId, gracePeriodMs);
        sleepGracePeriod();

        // Bekleme süresi sonrası tekrar kontrol (in-flight RabbitMQ mesajlarını elemek için)
        ExternalAccount confirmedAccount = fetchAccount(accountId);
        ExternalLedgerSummary confirmedLedger = fetchLedgerSummary(accountId);

        if (isConsistent(confirmedAccount.balance(), confirmedLedger.expectedNetBalance())) {
            log.info("Discrepancy resolved naturally within grace period for accountId={}", accountId);
            return;
        }

        // Aynı hesap için açık/incelenen bir incident zaten varsa tekrar kayıt açma
        if (incidentRepository.existsByAccountIdAndStatusIn(
                accountId, List.of(IncidentStatus.DETECTED, IncidentStatus.NEEDS_REVIEW))) {
            return;
        }

        Incident incident = createIncident(confirmedAccount, confirmedLedger);
        evaluateAndRepair(incident, confirmedAccount);
    }

    private Incident createIncident(ExternalAccount account, ExternalLedgerSummary ledger) {
        BigDecimal observed = account.balance();
        BigDecimal expected = ledger.expectedNetBalance();

        IncidentType type;
        if (observed.compareTo(BigDecimal.ZERO) < 0) {
            type = IncidentType.NEGATIVE_BALANCE_DETECTED;
        } else if (observed.compareTo(expected) < 0) {
            type = IncidentType.BALANCE_LOWER_THAN_LEDGER;
        } else {
            type = IncidentType.BALANCE_HIGHER_THAN_LEDGER;
        }

        Incident incident = Incident.builder()
                .accountId(account.id())
                .incidentType(type)
                .status(IncidentStatus.DETECTED)
                .expectedBalance(expected)
                .observedBalance(observed)
                .resolutionNote("Bekleme süresi sonunda kalıcı bakiye farkı tespit edildi.")
                .build();

        return incidentRepository.save(incident);
    }

    private void evaluateAndRepair(Incident incident, ExternalAccount account) {
        BigDecimal diff = incident.getExpectedBalance().subtract(incident.getObservedBalance()).abs();

        if (incident.getExpectedBalance().compareTo(BigDecimal.ZERO) < 0 || diff.compareTo(autoRepairLimit) > 0) {
            incident.setStatus(IncidentStatus.NEEDS_REVIEW);
            incident.setResolutionNote("Fark güvenlik eşiğini aşıyor veya negatif bakiye içeriyor; manuel incelemeye bırakıldı.");
            incidentRepository.save(incident);
            return;
        }

        String repairKey = "REPAIR-" + incident.getId();
        if (repairRecordRepository.existsByRepairKey(repairKey)) {
            return;
        }

        ReconcileAccountRequest request = new ReconcileAccountRequest(
                incident.getExpectedBalance(),
                account.version(),
                repairKey
        );

        try {
            sendReconcileRequest(account.id(), request);
            recordRepairSuccess(incident, repairKey);

        } catch (HttpClientErrorException.Conflict ex) {
            log.warn("Optimistic lock conflict for incidentId={}, will retry next cycle", incident.getId());
            recordRepairSkipped(incident, repairKey, "Eşzamanlı transfer nedeniyle sürüm çakıştı; sonraki döngüde tekrar kontrol edilecek.");

        } catch (RestClientException ex) {
            log.error("Auto-repair failed for incidentId={}", incident.getId(), ex);
            recordRepairFailed(incident, repairKey, ex.getMessage());
        }
    }

    private void recordRepairSuccess(Incident incident, String repairKey) {
        repairRecordRepository.save(RepairRecord.builder()
                .incident(incident)
                .repairKey(repairKey)
                .result(RepairResult.SUCCESS)
                .build());

        incident.setStatus(IncidentStatus.AUTO_REPAIRED);
        incident.setResolutionNote("Hesap bakiyesi ledger toplamına (" + incident.getExpectedBalance() + ") güvenle eşitlendi.");
        incidentRepository.save(incident);
    }

    private void recordRepairSkipped(Incident incident, String repairKey, String note) {
        repairRecordRepository.save(RepairRecord.builder()
                .incident(incident)
                .repairKey(repairKey)
                .result(RepairResult.SKIPPED)
                .build());

        incident.setResolutionNote(note);
        incidentRepository.save(incident);
    }

    private void recordRepairFailed(Incident incident, String repairKey, String errorMessage) {
        repairRecordRepository.save(RepairRecord.builder()
                .incident(incident)
                .repairKey(repairKey)
                .result(RepairResult.FAILED)
                .build());

        incident.setStatus(IncidentStatus.FAILED);
        incident.setResolutionNote("Onarım isteği başarısız oldu: " + errorMessage);
        incidentRepository.save(incident);
    }

    private boolean isConsistent(BigDecimal accountBalance, BigDecimal ledgerBalance) {
        return accountBalance != null && ledgerBalance != null
                && accountBalance.compareTo(ledgerBalance) == 0;
    }

    private List<ExternalAccount> fetchAllAccounts() {
        // Sayfalama ile tüm hesapları çekmek için döngü.Çok fazla hesap olursa liste şişer
        //düzeltilecek
        List<ExternalAccount> allAccounts = new ArrayList<>();
        int page = 0;
        PageResponse<ExternalAccount> response;

        do {
            int currentPage = page;
            response = accountRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v1/accounts")
                            .queryParam("page", currentPage)
                            .queryParam("size", 100)
                            .build())
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            if (response != null && response.content() != null) {
                allAccounts.addAll(response.content());
            }
            page++;
        } while (response != null && !response.last());

        return allAccounts;
    }

    private void sendReconcileRequest(UUID accountId, ReconcileAccountRequest request) {
        accountRestClient.post()
                .uri("/api/v1/accounts/{accountId}/reconcile", accountId)
                .body(request)
                .retrieve()
                .toBodilessEntity();
    }

    private ExternalAccount fetchAccount(UUID accountId) {
        return accountRestClient.get()
                .uri("/api/v1/accounts/{id}", accountId)
                .retrieve()
                .body(ExternalAccount.class);
    }

    private ExternalLedgerSummary fetchLedgerSummary(UUID accountId) {
        // Sayfalama sayesinde size=1 ile sadece expectedNetBalance alanını düşük yükle okur
        return transferRestClient.get()
                .uri("/api/v1/ledgers/accounts/{id}?page=0&size=1", accountId)
                .retrieve()
                .body(ExternalLedgerSummary.class);
    }

    private void sleepGracePeriod() {
        try {
            Thread.sleep(gracePeriodMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}