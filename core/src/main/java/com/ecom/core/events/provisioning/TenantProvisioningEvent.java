package com.ecom.core.events.provisioning;

import com.ecom.core.events.IntegrationEvent;

import java.time.Instant;
import java.util.UUID;

/**
 * Published by the auth service on {@code tenant.provisioning}, keyed by {@code tenantId}.
 *
 * @param provisioningId correlation id of one provisioning attempt. Services echo it in their
 *                       replies, so the orchestrator can ignore replies that belong to an older attempt.
 */
public record TenantProvisioningEvent(
        UUID eventId,
        TenantProvisioningEventType eventType,
        int eventVersion,
        Instant occurredAt,
        String source,
        String tenantId,
        String provisioningId,
        String companyCode,
        String companyName
) implements IntegrationEvent {

    public static final int CURRENT_VERSION = 1;

    public static TenantProvisioningEvent of(TenantProvisioningEventType type, String source, String tenantId,
                                             String provisioningId, String companyCode, String companyName) {
        return new TenantProvisioningEvent(UUID.randomUUID(), type, CURRENT_VERSION, Instant.now(), source,
                tenantId, provisioningId, companyCode, companyName);
    }
}
