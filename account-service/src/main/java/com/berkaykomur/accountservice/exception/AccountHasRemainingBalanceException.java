package com.berkaykomur.accountservice.exception;

public class AccountHasRemainingBalanceException extends BusinessException {
    public AccountHasRemainingBalanceException(String message) {
        super(message,"ACCOUNT_HAS_REMAINING_BALANCE");
    }
}
