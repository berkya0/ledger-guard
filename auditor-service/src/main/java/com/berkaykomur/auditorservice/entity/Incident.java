package com.berkaykomur.auditorservice.entity;

import com.berkaykomur.auditorservice.entity.enums.IncidentStatus;
import com.berkaykomur.auditorservice.entity.enums.IncidentType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "incidents")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "incident_type", nullable = false)
    private IncidentType incidentType;

    @CreationTimestamp
    @Column(name = "detected_at", nullable = false, updatable = false)
    private Instant detectedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private IncidentStatus status;

    @Column(name = "expected_balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal expectedBalance;

    @Column(name = "observed_balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal observedBalance;

    @Column(name = "resolution_note", length = 500)
    private String resolutionNote;
}