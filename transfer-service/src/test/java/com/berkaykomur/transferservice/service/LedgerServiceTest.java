package com.berkaykomur.transferservice.service;

import com.berkaykomur.transferservice.dto.AccountCreatedEvent;
import com.berkaykomur.transferservice.dto.AccountLedgerSummaryResponse;
import com.berkaykomur.transferservice.dto.LedgerEntryResponse;
import com.berkaykomur.transferservice.entity.AccountLedger;
import com.berkaykomur.transferservice.entity.EntryType;
import com.berkaykomur.transferservice.mapper.LedgerMapper;
import com.berkaykomur.transferservice.repository.AccountLedgerRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private AccountLedgerRepository accountLedgerRepository;

    @Mock
    private LedgerMapper ledgerMapper;

    @InjectMocks
    private LedgerService ledgerService;

    @Test
    void recordInitialBalance_savesPositiveBalanceAsCredit() {
        UUID accountId = UUID.randomUUID();
        BigDecimal balance = new BigDecimal("100.00");
        when(accountLedgerRepository.existsByAccountIdAndTransferIdIsNull(accountId)).thenReturn(false);
        ArgumentCaptor<AccountLedger> entryCaptor = ArgumentCaptor.forClass(AccountLedger.class);

        ledgerService.recordInitialBalance(new AccountCreatedEvent(accountId, balance));

        verify(accountLedgerRepository).save(entryCaptor.capture());
        AccountLedger entry = entryCaptor.getValue();
        assertThat(entry.getAccountId()).isEqualTo(accountId);
        assertThat(entry.getTransferId()).isNull();
        assertThat(entry.getAmount()).isEqualByComparingTo(balance);
        assertThat(entry.getEntryType()).isEqualTo(EntryType.CREDIT);
    }

    @Test
    void recordInitialBalance_ignoresNullZeroAndNegativeBalances() {
        UUID accountId = UUID.randomUUID();

        ledgerService.recordInitialBalance(new AccountCreatedEvent(accountId, null));
        ledgerService.recordInitialBalance(new AccountCreatedEvent(accountId, BigDecimal.ZERO));
        ledgerService.recordInitialBalance(new AccountCreatedEvent(accountId, new BigDecimal("-1.00")));

        verifyNoInteractions(accountLedgerRepository);
    }

    @Test
    void recordInitialBalance_skipsDuplicateInitialBalance() {
        UUID accountId = UUID.randomUUID();
        when(accountLedgerRepository.existsByAccountIdAndTransferIdIsNull(accountId)).thenReturn(true);

        ledgerService.recordInitialBalance(new AccountCreatedEvent(accountId, BigDecimal.TEN));

        verify(accountLedgerRepository).existsByAccountIdAndTransferIdIsNull(accountId);
        verify(accountLedgerRepository, never()).save(org.mockito.ArgumentMatchers.any(AccountLedger.class));
    }

    @Test
    void getAccountLedgerSummary_returnsBalanceAndPagedEntries() {
        UUID accountId = UUID.randomUUID();
        PageRequest pageable = PageRequest.of(0, 10);
        AccountLedger ledger = AccountLedger.builder()
                .id(UUID.randomUUID())
                .accountId(accountId)
                .amount(new BigDecimal("15.00"))
                .entryType(EntryType.CREDIT)
                .build();
        LedgerEntryResponse entryResponse = new LedgerEntryResponse(
                ledger.getId(), accountId, null, ledger.getAmount(), ledger.getEntryType(), null);
        when(accountLedgerRepository.calculateNetBalanceByAccountId(accountId))
                .thenReturn(new BigDecimal("75.00"));
        when(accountLedgerRepository.findAllByAccountId(accountId, pageable))
                .thenReturn(new PageImpl<>(List.of(ledger), pageable, 1));
        when(ledgerMapper.toResponse(ledger)).thenReturn(entryResponse);

        AccountLedgerSummaryResponse response = ledgerService.getAccountLedgerSummary(accountId, pageable);

        assertThat(response.accountId()).isEqualTo(accountId);
        assertThat(response.expectedNetBalance()).isEqualByComparingTo("75.00");
        assertThat(response.entryCount()).isEqualTo(1);
        assertThat(response.entries().getContent()).containsExactly(entryResponse);
    }
}
