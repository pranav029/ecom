package com.ecom.provision.messaging;

import com.ecom.core.constants.KafkaTopics;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import org.springframework.kafka.core.KafkaTemplate;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Sends replies to the orchestrator synchronously. If a reply cannot be sent, the exception reaches the
 * listener container, which re-delivers the request. Provisioning is idempotent, so redoing it is safe,
 * and the reply is never lost.
 */
public class ProvisioningStatusPublisher {
    private static final long SEND_TIMEOUT_SECONDS = 10;

    private final KafkaTemplate<String, ServiceProvisioningStatusEvent> kafkaTemplate;

    public ProvisioningStatusPublisher(KafkaTemplate<String, ServiceProvisioningStatusEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    public void publish(ServiceProvisioningStatusEvent event) {
        try {
            kafkaTemplate.send(KafkaTopics.TENANT_PROVISIONING_STATUS, event.tenantId(), event)
                    .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing " + event.eventType(), e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Could not publish " + event.eventType() + " for tenant " + event.tenantId(), e);
        }
    }
}
