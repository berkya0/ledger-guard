package com.berkaykomur.transferservice.service;

import com.berkaykomur.transferservice.dto.CreateTransferRequest;
import com.berkaykomur.transferservice.dto.TransferInitiatedEvent;
import com.berkaykomur.transferservice.dto.TransferResponse;
import com.berkaykomur.transferservice.dto.TransferResultEvent;
import com.berkaykomur.transferservice.entity.AccountLedger;
import com.berkaykomur.transferservice.entity.EntryType;
import com.berkaykomur.transferservice.entity.Transfer;
import com.berkaykomur.transferservice.entity.TransferStatus;
import com.berkaykomur.transferservice.exception.SameAccountTransferException;
import com.berkaykomur.transferservice.exception.TransferNotFoundException;
import com.berkaykomur.transferservice.mapper.TransferMapper;
import com.berkaykomur.transferservice.repository.AccountLedgerRepository;
import com.berkaykomur.transferservice.repository.TransferRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TransferServiceTest {

    @Mock
    private TransferRepository transferRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @Mock
    private AccountLedgerRepository accountLedgerRepository;

    @Mock
    private TransferMapper transferMapper;

    @Captor
    private ArgumentCaptor<Iterable<AccountLedger>> ledgerEntriesCaptor;

    @InjectMocks
    private TransferService transferService;

    @Test
    void initiateTransfer_savesTransferLedgerEntriesAndPublishesEvent() {
        UUID senderId = UUID.randomUUID();
        UUID receiverId = UUID.randomUUID();
        UUID transferId = UUID.randomUUID();
        BigDecimal amount = new BigDecimal("25.50");
        CreateTransferRequest request = new CreateTransferRequest(senderId, receiverId, amount);
        Transfer transfer = transfer(transferId, senderId, receiverId, amount);
        TransferResponse response = new TransferResponse(
                transferId, senderId, receiverId, amount, TransferStatus.INITIATED, null, null);
        TransferInitiatedEvent initiatedEvent = new TransferInitiatedEvent(
                transferId, senderId, receiverId, amount);

        when(transferMapper.toEntity(request)).thenReturn(transfer);
        when(transferRepository.save(transfer)).thenReturn(transfer);
        when(transferMapper.toInitiatedEvent(transfer)).thenReturn(initiatedEvent);
        when(transferMapper.toResponse(transfer)).thenReturn(response);

        assertThat(transferService.initiateTransfer(request)).isSameAs(response);

        verify(transferRepository).save(transfer);
        verify(accountLedgerRepository).saveAll(ledgerEntriesCaptor.capture());
        List<AccountLedger> entries = StreamSupport.stream(
                ledgerEntriesCaptor.getValue().spliterator(), false).toList();
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).getAccountId()).isEqualTo(senderId);
        assertThat(entries.get(0).getTransferId()).isEqualTo(transferId);
        assertThat(entries.get(0).getAmount()).isEqualByComparingTo(amount);
        assertThat(entries.get(0).getEntryType()).isEqualTo(EntryType.DEBIT);
        assertThat(entries.get(1).getAccountId()).isEqualTo(receiverId);
        assertThat(entries.get(1).getTransferId()).isEqualTo(transferId);
        assertThat(entries.get(1).getAmount()).isEqualByComparingTo(amount);
        assertThat(entries.get(1).getEntryType()).isEqualTo(EntryType.CREDIT);
        verify(eventPublisher).publishEvent(initiatedEvent);
    }

    @Test
    void initiateTransfer_rejectsTransfersBetweenTheSameAccount() {
        UUID accountId = UUID.randomUUID();
        CreateTransferRequest request = new CreateTransferRequest(
                accountId, accountId, BigDecimal.ONE);

        assertThatThrownBy(() -> transferService.initiateTransfer(request))
                .isInstanceOf(SameAccountTransferException.class);

        verifyNoInteractions(transferRepository, eventPublisher, accountLedgerRepository, transferMapper);
    }

    @Test
    void handleTransferResult_marksTransferCompletedOnSuccess() {
        Transfer transfer = transfer();
        TransferResultEvent event = resultEvent(transfer.getId(), true, null);
        when(transferRepository.findByIdAndIsActiveTrue(transfer.getId())).thenReturn(Optional.of(transfer));

        transferService.handleTransferResult(event);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        verify(transferRepository).saveAndFlush(transfer);
        verifyNoInteractions(accountLedgerRepository);
    }

    @Test
    void handleTransferResult_marksTransferFailedAndRecordsCompensatingEntries() {
        Transfer transfer = transfer();
        String failureReason = "Insufficient balance";
        TransferResultEvent event = resultEvent(transfer.getId(), false, failureReason);
        when(transferRepository.findByIdAndIsActiveTrue(transfer.getId())).thenReturn(Optional.of(transfer));

        transferService.handleTransferResult(event);

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.FAILED);
        assertThat(transfer.getFailureReason()).isEqualTo(failureReason);
        verify(accountLedgerRepository).saveAll(ledgerEntriesCaptor.capture());
        List<AccountLedger> entries = StreamSupport.stream(
                ledgerEntriesCaptor.getValue().spliterator(), false).toList();
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).getAccountId()).isEqualTo(transfer.getReceiverAccountId());
        assertThat(entries.get(0).getEntryType()).isEqualTo(EntryType.DEBIT);
        assertThat(entries.get(1).getAccountId()).isEqualTo(transfer.getSenderAccountId());
        assertThat(entries.get(1).getEntryType()).isEqualTo(EntryType.CREDIT);
        assertThat(entries).allSatisfy(entry -> {
            assertThat(entry.getTransferId()).isEqualTo(transfer.getId());
            assertThat(entry.getAmount()).isEqualByComparingTo(transfer.getAmount());
        });
        verify(transferRepository).saveAndFlush(transfer);
    }

    @Test
    void handleTransferResult_ignoresDuplicateResultForProcessedTransfer() {
        Transfer transfer = transfer();
        transfer.setStatus(TransferStatus.COMPLETED);
        when(transferRepository.findByIdAndIsActiveTrue(transfer.getId())).thenReturn(Optional.of(transfer));

        transferService.handleTransferResult(resultEvent(transfer.getId(), false, "late failure"));

        assertThat(transfer.getStatus()).isEqualTo(TransferStatus.COMPLETED);
        verify(transferRepository, never()).saveAndFlush(transfer);
        verifyNoInteractions(accountLedgerRepository);
    }

    @Test
    void handleTransferResult_throwsWhenTransferDoesNotExist() {
        UUID transferId = UUID.randomUUID();
        when(transferRepository.findByIdAndIsActiveTrue(transferId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.handleTransferResult(resultEvent(transferId, true, null)))
                .isInstanceOf(TransferNotFoundException.class);

        verify(transferRepository, never()).saveAndFlush(org.mockito.ArgumentMatchers.any(Transfer.class));
        verifyNoInteractions(accountLedgerRepository);
    }

    @Test
    void getTransferById_returnsMappedTransferWhenFound() {
        Transfer transfer = transfer();
        TransferResponse response = new TransferResponse(
                transfer.getId(), transfer.getSenderAccountId(), transfer.getReceiverAccountId(),
                transfer.getAmount(), transfer.getStatus(), null, null);
        when(transferRepository.findByIdAndIsActiveTrue(transfer.getId())).thenReturn(Optional.of(transfer));
        when(transferMapper.toResponse(transfer)).thenReturn(response);

        assertThat(transferService.getTransferById(transfer.getId())).isSameAs(response);
        verify(transferMapper).toResponse(transfer);
    }

    @Test
    void getTransferById_throwsWhenTransferDoesNotExist() {
        UUID transferId = UUID.randomUUID();
        when(transferRepository.findByIdAndIsActiveTrue(transferId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transferService.getTransferById(transferId))
                .isInstanceOf(TransferNotFoundException.class);

        verify(transferMapper, never()).toResponse(org.mockito.ArgumentMatchers.any(Transfer.class));
    }

    private static Transfer transfer() {
        return transfer(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), new BigDecimal("25.50"));
    }

    private static Transfer transfer(UUID id, UUID senderId, UUID receiverId, BigDecimal amount) {
        return Transfer.builder()
                .id(id)
                .senderAccountId(senderId)
                .receiverAccountId(receiverId)
                .amount(amount)
                .status(TransferStatus.INITIATED)
                .isActive(true)
                .build();
    }

    private static TransferResultEvent resultEvent(UUID transferId, boolean success, String failureReason) {
        return new TransferResultEvent(transferId, success, failureReason, Instant.now());
    }
}
