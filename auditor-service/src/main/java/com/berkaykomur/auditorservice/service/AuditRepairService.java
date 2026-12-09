package com.berkaykomur.auditorservice.service;

import com.berkaykomur.auditorservice.client.ExternalServiceClient;
import com.berkaykomur.auditorservice.dto.external.ExternalAccount;
import com.berkaykomur.auditorservice.dto.external.ExternalLedgerSummary;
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
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.math.BigDecimal;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuditRepairService {

    private final ExternalServiceClient externalServiceClient;
    private final IncidentRepository incidentRepository;
    private final RepairRecordRepository repairRecordRepository;

    @Value("${auditor.auto-repair-limit}")
    private BigDecimal autoRepairLimit;

    public void handleDiscrepancy(ExternalAccount account, ExternalLedgerSummary ledger) {
        // Aynı hesap için açık/incelenen bir incident zaten varsa tekrar kayıt açma
        if (incidentRepository.existsByAccountIdAndStatusIn(
                account.id(), List.of(IncidentStatus.DETECTED, IncidentStatus.NEEDS_REVIEW))) {
            return;
        }

        Incident incident = createIncident(account, ledger);
        evaluateAndRepair(incident, account);
    }

    private Incident createIncident(ExternalAccount account, ExternalLedgerSummary ledger) {
        BigDecimal observed = account.balance();
        BigDecimal expected = ledger.expectedNetBalance();

        IncidentType type = resolveIncidentType(observed, expected);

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

    private IncidentType resolveIncidentType(BigDecimal observed, BigDecimal expected) {
        if (observed.compareTo(BigDecimal.ZERO) < 0) {
            return IncidentType.NEGATIVE_BALANCE_DETECTED;
        }
        if (observed.compareTo(expected) < 0) {
            return IncidentType.BALANCE_LOWER_THAN_LEDGER;
        }
        return IncidentType.BALANCE_HIGHER_THAN_LEDGER;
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
            externalServiceClient.sendReconcileRequest(account.id(), request);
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
}