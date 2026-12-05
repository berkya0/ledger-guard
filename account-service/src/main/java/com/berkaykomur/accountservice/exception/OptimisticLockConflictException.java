package com.berkaykomur.accountservice.exception;

public class OptimisticLockConflictException extends BaseException {

    public OptimisticLockConflictException(String message) {
        super("OPTIMISTIC_LOCK_CONFLICT", message);
    }
}