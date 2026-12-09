package com.berkaykomur.auditorservice.client;

import com.berkaykomur.auditorservice.dto.external.ExternalAccount;
import com.berkaykomur.auditorservice.dto.external.ExternalLedgerSummary;
import com.berkaykomur.auditorservice.dto.external.PageResponse;
import com.berkaykomur.auditorservice.dto.external.ReconcileAccountRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ExternalServiceClient {

    private final RestClient accountRestClient;
    private final RestClient transferRestClient;

    //optimizasyon gerekebilir şimdilik temel seviyede böyle kalacakk

    public ExternalAccount getAccount(UUID accountId) {
        return accountRestClient.get()
                .uri("/api/v1/accounts/{id}", accountId)
                .retrieve()
                .body(ExternalAccount.class);
    }

    public List<ExternalAccount> getAllAccounts() {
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

    public void sendReconcileRequest(UUID accountId, ReconcileAccountRequest request) {
        accountRestClient.post()
                .uri("/api/v1/accounts/{accountId}/reconcile", accountId)
                .body(request)
                .retrieve()
                .toBodilessEntity();
    }

    public ExternalLedgerSummary getLedgerSummary(UUID accountId) {
        return transferRestClient.get()
                .uri("/api/v1/ledgers/accounts/{id}?page=0&size=1", accountId)
                .retrieve()
                .body(ExternalLedgerSummary.class);
    }
}