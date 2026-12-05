package com.berkaykomur.transferservice.mapper;

import com.berkaykomur.transferservice.dto.CreateTransferRequest;
import com.berkaykomur.transferservice.dto.TransferInitiatedEvent;
import com.berkaykomur.transferservice.dto.TransferResponse;
import com.berkaykomur.transferservice.entity.Transfer;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface TransferMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "failureReason", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    Transfer toEntity(CreateTransferRequest request);

    TransferResponse toResponse(Transfer transfer);

    @Mapping(target = "transferId", source = "id")
    TransferInitiatedEvent toInitiatedEvent(Transfer transfer);
}
