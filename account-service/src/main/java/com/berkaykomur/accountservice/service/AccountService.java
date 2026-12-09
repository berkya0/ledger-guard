package com.berkaykomur.accountservice.service;

import com.berkaykomur.accountservice.dto.*;
import com.berkaykomur.accountservice.entity.Account;
import com.berkaykomur.accountservice.entity.ProcessedTransfer;
import com.berkaykomur.accountservice.entity.ReconciliationLog;
import com.berkaykomur.accountservice.exception.*;
import com.berkaykomur.accountservice.mapper.AccountMapper;
import com.berkaykomur.accountservice.mapper.ReconciliationMapper;
import com.berkaykomur.accountservice.repository.AccountRepository;
import com.berkaykomur.accountservice.repository.ProcessedTransferRepository;
import com.berkaykomur.accountservice.repository.ReconciliationLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class AccountService {

    private final AccountMapper accountMapper;
    private final AccountRepository accountRepository;
    private final ProcessedTransferRepository processedTransferRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final ReconciliationLogRepository reconciliationLogRepository;
    private final ReconciliationMapper reconciliationMapper;

    @Transactional
    public AccountResponse createAccount(AccountRequest request) {
        log.info("Creating account for owner: {} balance: {}", request.ownerName(), request.balance());
        Account newAccount =accountMapper.toEntity(request);
        Account savedAccount = accountRepository.saveAndFlush(newAccount);
        if (savedAccount.getBalance().compareTo(BigDecimal.ZERO) > 0) {
            eventPublisher.publishEvent(
                    new AccountCreatedEvent(savedAccount.getId(), savedAccount.getBalance())
            );
        }
        return accountMapper.toResponse(savedAccount);
    }

    public AccountResponse getAccountById(UUID accountId) {
        log.info("Fetching account with ID: {}", accountId);
        return accountRepository.findByIdAndIsActiveTrue(accountId)
                .map(accountMapper::toResponse)
                .orElseThrow(() -> new AccountNotFoundException("Account not found with ID: " + accountId));
    }

    @Transactional(readOnly = true)
    public Page<AccountResponse> getAllAccounts(Pageable pageable) {
        log.info("Fetching accounts - page: {}, size: {}", pageable.getPageNumber(), pageable.getPageSize());
        return accountRepository.findAllByIsActiveTrue(pageable)
                .map(accountMapper::toResponse);
    }

    @Transactional
    public void deleteAccount(UUID accountId) {
        log.info("Deactivating account with ID: {}", accountId);

        Account account = accountRepository.findByIdAndIsActiveTrue(accountId)
                .orElseThrow(() -> new AccountNotFoundException(
                        "Account not found with ID: " + accountId));

        if (!account.isActive()) {
            throw new AccountAlreadyDeactivatedException(
                    "Account is already deactivated: " + accountId);
        }
        if (account.getBalance().compareTo(BigDecimal.ZERO) > 0) {
            throw new AccountHasRemainingBalanceException(
                    "Cannot deactivate account with non-zero balance: " + account.getBalance());
        }

        account.setActive(false);
        accountRepository.save(account);
    }

    @Transactional
    @Retryable(
            includes = ObjectOptimisticLockingFailureException.class,
            maxRetries = 3,
            delay = 50,
            jitter = 25,
            multiplier = 2.0
    ) //çakışmaları önlemek için optimistik kilitleme hatalarında yeniden deneme
    public void applyTransfer(TransferRequest request) {
        if (processedTransferRepository.existsById(request.transferId())) {
            log.warn("Transfer with ID {} has already been processed. Skipping duplicate event.", request.transferId());
            return;
        }

        if (request.senderAccountId().equals(request.receiverAccountId())) {
            throw new SameAccountTransferException("Sender and receiver account IDs cannot be the same.");
        }

        log.info("Applying transfer {} from {} to {} of amount {}",
                request.transferId(), request.senderAccountId(), request.receiverAccountId(), request.amount());

        Account senderAccount = accountRepository.findByIdAndIsActiveTrue(request.senderAccountId())
                .orElseThrow(() -> new AccountNotFoundException("Sender account not found with ID: " + request.senderAccountId()));
        Account receiverAccount = accountRepository.findByIdAndIsActiveTrue(request.receiverAccountId())
                .orElseThrow(() -> new AccountNotFoundException("Receiver account not found with ID: " + request.receiverAccountId()));

        senderAccount.debit(request.amount());
        receiverAccount.credit(request.amount());

        accountRepository.save(senderAccount);
        accountRepository.save(receiverAccount);

        processedTransferRepository.save(new ProcessedTransfer(request.transferId(), Instant.now()));
        eventPublisher.publishEvent(TransferResultEvent.completed(request.transferId()));
    }

    @Transactional
    public AccountResponse reconcileAccount(UUID accountId, ReconcileAccountRequest request) {
        Account account = accountRepository.findByIdAndIsActiveTrue(accountId)
                .orElseThrow(() -> new AccountNotFoundException("Account not found with id: " + accountId));

        // 1. Idempotency kontrolü: Aynı repairKey daha önce işlendiyse bakiyeyi tekrar ezme
        if (reconciliationLogRepository.existsByRepairKey(request.repairKey())) {
            return accountMapper.toResponse(account);
        }

        // 2. Optimistic Locking kontrolü: Denetçinin gördüğü sürümden sonra işlem yapılmışsa 409 dön
        if (!Objects.equals(account.getVersion(), request.expectedVersion())) {
            throw new OptimisticLockConflictException(
                    String.format("Version conflict for account %s. Expected: %d, actual: %d",
                            accountId, request.expectedVersion(), account.getVersion())
            );
        }

        ReconciliationLog reconciliationLog = reconciliationMapper.toReconciliationLog(account, request);

        account.reconcileBalance(request.expectedBalance());
        Account savedAccount = accountRepository.save(account);
        reconciliationLogRepository.save(reconciliationLog);


        return accountMapper.toResponse(savedAccount);
    }

}
