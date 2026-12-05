package com.berkaykomur.auditorservice.repository;

import com.berkaykomur.auditorservice.entity.Incident;
import com.berkaykomur.auditorservice.entity.enums.IncidentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.UUID;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {

    boolean existsByAccountIdAndStatusIn(UUID accountId, Collection<IncidentStatus> statuses);

    Page<Incident> findAllByOrderByDetectedAtDesc(Pageable pageable);

    long countByStatus(IncidentStatus status);
}