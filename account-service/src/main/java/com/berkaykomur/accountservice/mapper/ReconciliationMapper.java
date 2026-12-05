package com.berkaykomur.accountservice.mapper;

import com.berkaykomur.accountservice.dto.ReconcileAccountRequest;
import com.berkaykomur.accountservice.entity.Account;
import com.berkaykomur.accountservice.entity.ReconciliationLog;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ReconciliationMapper {

    @Mapping(source = "account.id", target = "accountId")
    @Mapping(source = "account.balance", target = "previousBalance")
    @Mapping(source = "request.expectedBalance", target = "newBalance")
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    ReconciliationLog toReconciliationLog(Account account, ReconcileAccountRequest request);
}