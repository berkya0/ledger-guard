package com.berkaykomur.auditorservice.repository;

import com.berkaykomur.auditorservice.entity.RepairRecord;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface RepairRecordRepository extends JpaRepository<RepairRecord, UUID> {

    boolean existsByRepairKey(String repairKey);

    List<RepairRecord> findAllByIncidentIdOrderByCreatedAtDesc(UUID incidentId);
}