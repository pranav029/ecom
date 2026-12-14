package com.ecom.core.events.provisioning;

import com.ecom.core.events.IntegrationEvent;

import java.time.Instant;
import java.util.UUID;

/**
 * Published by every tenant-aware service on {@code tenant.provisioning.status}, keyed by {@code tenantId},
 * in reply to a {@link TenantProvisioningEvent}.
 *
 * @param provisioningId copied from the request this event replies to
 * @param failureReason  set only for the {@code *_FAILED} event types
 */
public record ServiceProvisioningStatusEvent(
        UUID eventId,
        ServiceProvisioningEventType eventType,
        int eventVersion,
        Instant occurredAt,
        String source,
        String tenantId,
        String provisioningId,
        ServiceType service,
        String failureReason
) implements IntegrationEvent {

    public static final int CURRENT_VERSION = 1;

    public static ServiceProvisioningStatusEvent replyTo(TenantProvisioningEvent request, ServiceProvisioningEventType type,
                                                         String source, ServiceType service, String failureReason) {
        return new ServiceProvisioningStatusEvent(UUID.randomUUID(), type, CURRENT_VERSION, Instant.now(), source,
                request.tenantId(), request.provisioningId(), service, failureReason);
    }
}
