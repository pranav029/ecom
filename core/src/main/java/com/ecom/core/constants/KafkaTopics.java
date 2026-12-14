package com.ecom.core.constants;

/**
 * Kafka topic names shared across services.
 * <p>
 * Every message on these topics is keyed by {@code tenantId}, so all messages for one tenant
 * land on the same partition and are consumed in the order they were produced.
 */
public final class KafkaTopics {

    /**
     * Requests from the auth service (saga orchestrator) to the tenant-aware services
     * to provision or deprovision a tenant. Payload: {@code TenantProvisioningEvent}.
     */
    public static final String TENANT_PROVISIONING = "tenant.provisioning";

    /**
     * Replies from the tenant-aware services back to the orchestrator.
     * Payload: {@code ServiceProvisioningStatusEvent}.
     */
    public static final String TENANT_PROVISIONING_STATUS = "tenant.provisioning.status";

    /** Suffix of the dead-letter topic that receives records a consumer could not process. */
    public static final String DEAD_LETTER_SUFFIX = ".dlt";

    private KafkaTopics() {
    }

    public static String deadLetterTopic(String topic) {
        return topic + DEAD_LETTER_SUFFIX;
    }
}
