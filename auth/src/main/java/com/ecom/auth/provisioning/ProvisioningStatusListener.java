package com.ecom.auth.provisioning;

import com.ecom.core.constants.KafkaTopics;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class ProvisioningStatusListener {
    private final TenantProvisioningSaga saga;

    @KafkaListener(
            id = "auth.tenant-provisioning-status",
            topics = KafkaTopics.TENANT_PROVISIONING_STATUS,
            groupId = "${spring.application.name}.tenant-provisioning-status",
            containerFactory = ProvisioningMessagingConfig.STATUS_CONTAINER_FACTORY)
    public void onServiceStatus(ServiceProvisioningStatusEvent event) {
        log.info("Received {} from {} for tenant {} (eventId {})",
                event.eventType(), event.service(), event.tenantId(), event.eventId());
        saga.onServiceStatus(event);
    }
}
