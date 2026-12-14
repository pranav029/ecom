package com.ecom.auth.entities;

import com.ecom.core.entities.AbstractEntity;
import com.ecom.core.events.provisioning.ServiceType;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;

/** Progress of one service in the current provisioning attempt of a tenant. One row per (tenant, service). */
@Data
@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor
@NoArgsConstructor
@SuperBuilder
@Entity
@Table(name = "provision",
        uniqueConstraints = @UniqueConstraint(name = "uk_provision_tenant_service", columnNames = {"tenant_id", "service_type"}))
public class Provision extends AbstractEntity {
    @Column(name = "tenant_id", nullable = false)
    private String tenantId;

    @Enumerated(EnumType.STRING)
    @Column(name = "service_type", nullable = false)
    private ServiceType serviceType;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "state", nullable = false)
    private ProvisionState state = ProvisionState.PENDING;

    /** The attempt this row belongs to; equals {@link Tenant#getProvisioningId()} of the current attempt. */
    @Column(name = "provisioning_id", nullable = false)
    private String provisioningId;

    @Column(name = "failure_reason", length = 1000)
    private String failureReason;
}
