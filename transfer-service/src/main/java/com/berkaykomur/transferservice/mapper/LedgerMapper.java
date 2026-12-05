package com.berkaykomur.transferservice.mapper;

import com.berkaykomur.transferservice.dto.LedgerEntryResponse;
import com.berkaykomur.transferservice.entity.AccountLedger;
import org.mapstruct.Mapper;

@Mapper(componentModel = "spring")
public interface LedgerMapper {

    LedgerEntryResponse toResponse(AccountLedger ledger);
}
