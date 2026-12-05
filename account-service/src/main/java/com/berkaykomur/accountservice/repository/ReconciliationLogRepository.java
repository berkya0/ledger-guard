package com.berkaykomur.accountservice.repository;

import com.berkaykomur.accountservice.entity.ReconciliationLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ReconciliationLogRepository extends JpaRepository<ReconciliationLog, UUID> {

    boolean existsByRepairKey(String repairKey);
}