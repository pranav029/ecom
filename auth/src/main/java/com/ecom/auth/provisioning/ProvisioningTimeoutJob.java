package com.ecom.auth.provisioning;

import com.ecom.auth.entities.ProvisionState;
import com.ecom.auth.repositories.ProvisionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/** Fails provisioning attempts that some service never answered, for example because it was down. */
@Slf4j
@Component
public class ProvisioningTimeoutJob {
    private final ProvisionRepository provisionRepository;
    private final TenantProvisioningSaga saga;
    private final Duration timeout;

    public ProvisioningTimeoutJob(ProvisionRepository provisionRepository, TenantProvisioningSaga saga,
                                  @Value("${provisioning.timeout:PT10M}") Duration timeout) {
        this.provisionRepository = provisionRepository;
        this.saga = saga;
        this.timeout = timeout;
    }

    @Scheduled(fixedDelayString = "${provisioning.timeout-check-interval:PT1M}")
    public void failStalledProvisioning() {
        LocalDateTime cutoff = LocalDateTime.now().minus(timeout);
        for (String tenantId : provisionRepository.findTenantIdsInStateSince(ProvisionState.PENDING, cutoff)) {
            try {
                saga.timeOutIfStalled(tenantId, timeout);
            } catch (RuntimeException e) {
                log.error("Could not time out provisioning of tenant {}", tenantId, e);
            }
        }
    }
}
