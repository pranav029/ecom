package com.ecom.provision.messaging;

import com.ecom.core.constants.KafkaTopics;
import com.ecom.core.events.provisioning.ServiceProvisioningEventType;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import com.ecom.core.events.provisioning.ServiceType;
import com.ecom.core.events.provisioning.TenantProvisioningEvent;
import com.ecom.provision.exception.TenantProvisioningException;
import com.ecom.provision.service.ProvisionService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;

/**
 * Takes part in the tenant provisioning saga that the auth service orchestrates.
 * <p>
 * The consumer group is {@code <spring.application.name>.tenant-provisioning}, one group per service,
 * so every service receives every request. A provisioning failure is a business outcome and is reported
 * to the orchestrator, which then compensates. Infrastructure failures, such as being unable to publish
 * the reply, are thrown so that the container retries and finally dead-letters the record.
 */
@Slf4j
public class TenantProvisioningListener {
    public static final String CONTAINER_FACTORY = "tenantProvisioningListenerContainerFactory";

    private final ProvisionService provisionService;
    private final ProvisioningStatusPublisher publisher;
    private final ServiceType service;
    private final String source;

    public TenantProvisioningListener(ProvisionService provisionService, ProvisioningStatusPublisher publisher,
                                      ServiceType service, String source) {
        this.provisionService = provisionService;
        this.publisher = publisher;
        this.service = service;
        this.source = source;
    }

    @KafkaListener(
            id = "${spring.application.name}.tenant-provisioning",
            topics = KafkaTopics.TENANT_PROVISIONING,
            groupId = "${spring.application.name}.tenant-provisioning",
            containerFactory = CONTAINER_FACTORY)
    public void onTenantProvisioningEvent(TenantProvisioningEvent event) {
        log.info("Received {} for tenant {} (provisioningId {}, eventId {})",
                event.eventType(), event.tenantId(), event.provisioningId(), event.eventId());

        switch (event.eventType()) {
            case TENANT_PROVISIONING_REQUESTED -> handle(event,
                    () -> provisionService.provisionTenant(event.tenantId()),
                    ServiceProvisioningEventType.SERVICE_PROVISIONED,
                    ServiceProvisioningEventType.SERVICE_PROVISIONING_FAILED);
            case TENANT_DEPROVISIONING_REQUESTED -> handle(event,
                    () -> provisionService.deprovisionTenant(event.tenantId()),
                    ServiceProvisioningEventType.SERVICE_DEPROVISIONED,
                    ServiceProvisioningEventType.SERVICE_DEPROVISIONING_FAILED);
        }
    }

    private void handle(TenantProvisioningEvent request, Runnable action,
                        ServiceProvisioningEventType success, ServiceProvisioningEventType failure) {
        ServiceProvisioningStatusEvent reply;
        try {
            action.run();
            reply = ServiceProvisioningStatusEvent.replyTo(request, success, source, service, null);
        } catch (TenantProvisioningException | IllegalArgumentException e) {
            reply = ServiceProvisioningStatusEvent.replyTo(request, failure, source, service, e.getMessage());
        }
        publisher.publish(reply);
        log.info("Replied {} for tenant {}", reply.eventType(), request.tenantId());
    }
}
