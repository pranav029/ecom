package com.ecom.core.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Metadata every event published between services carries.
 *
 * <ul>
 *     <li>{@code eventId} is unique per event, so consumers can detect duplicates.</li>
 *     <li>{@code eventVersion} is the payload schema version. Bump it on breaking changes.</li>
 *     <li>{@code occurredAt} is when the fact happened, in UTC.</li>
 *     <li>{@code source} is the name of the producing service.</li>
 *     <li>{@code tenantId} is also the Kafka message key, so events for one tenant stay ordered.</li>
 * </ul>
 */
public interface IntegrationEvent {
    UUID eventId();

    int eventVersion();

    Instant occurredAt();

    String source();

    String tenantId();
}
