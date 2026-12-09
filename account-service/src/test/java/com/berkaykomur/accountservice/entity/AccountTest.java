package com.berkaykomur.accountservice.entity;

import com.berkaykomur.accountservice.exception.InsufficientBalanceException;
import com.berkaykomur.accountservice.exception.InvalidTransferAmountException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    @Test
    void credit_increasesBalance() {
        Account account = accountWithBalance("10.00");

        account.credit(new BigDecimal("2.50"));

        assertThat(account.getBalance()).isEqualByComparingTo("12.50");
    }

    @Test
    void credit_rejectsNullAndNonPositiveAmounts() {
        Account account = accountWithBalance("10.00");

        assertThatThrownBy(() -> account.credit(null))
                .isInstanceOf(InvalidTransferAmountException.class);
        assertThatThrownBy(() -> account.credit(BigDecimal.ZERO))
                .isInstanceOf(InvalidTransferAmountException.class);
        assertThatThrownBy(() -> account.credit(BigDecimal.ONE.negate()))
                .isInstanceOf(InvalidTransferAmountException.class);

        assertThat(account.getBalance()).isEqualByComparingTo("10.00");
    }

    @Test
    void debit_decreasesBalanceAndRejectsInsufficientFunds() {
        Account account = accountWithBalance("10.00");

        account.debit(new BigDecimal("3.00"));

        assertThat(account.getBalance()).isEqualByComparingTo("7.00");
        assertThatThrownBy(() -> account.debit(new BigDecimal("8.00")))
                .isInstanceOf(InsufficientBalanceException.class);
        assertThat(account.getBalance()).isEqualByComparingTo("7.00");
    }

    @Test
    void debit_rejectsNullAndNonPositiveAmounts() {
        Account account = accountWithBalance("10.00");

        assertThatThrownBy(() -> account.debit(null))
                .isInstanceOf(InvalidTransferAmountException.class);
        assertThatThrownBy(() -> account.debit(BigDecimal.ZERO))
                .isInstanceOf(InvalidTransferAmountException.class);
        assertThatThrownBy(() -> account.debit(BigDecimal.ONE.negate()))
                .isInstanceOf(InvalidTransferAmountException.class);
    }

    @Test
    void reconcileBalance_setsNonNegativeTargetAndRejectsInvalidTargets() {
        Account account = accountWithBalance("10.00");

        account.reconcileBalance(BigDecimal.ZERO);

        assertThat(account.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThatThrownBy(() -> account.reconcileBalance(BigDecimal.ONE.negate()))
                .isInstanceOf(InvalidTransferAmountException.class);
        assertThatThrownBy(() -> account.reconcileBalance(null))
                .isInstanceOf(InvalidTransferAmountException.class);
        assertThat(account.getBalance()).isEqualByComparingTo(BigDecimal.ZERO);
    }

    private static Account accountWithBalance(String balance) {
        return Account.builder().balance(new BigDecimal(balance)).build();
    }
}
