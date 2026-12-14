package com.ecom.auth.provisioning;

import com.ecom.auth.entities.Provision;
import com.ecom.auth.entities.ProvisionState;
import com.ecom.auth.entities.Tenant;
import com.ecom.auth.entities.TenantStatus;
import com.ecom.auth.entities.User;
import com.ecom.auth.entities.UserRole;
import com.ecom.auth.outbox.OutboxService;
import com.ecom.auth.repositories.ProvisionRepository;
import com.ecom.auth.repositories.TenantRepository;
import com.ecom.auth.repositories.UserRepository;
import com.ecom.core.constants.KafkaTopics;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import com.ecom.core.events.provisioning.ServiceType;
import com.ecom.core.events.provisioning.TenantProvisioningEvent;
import com.ecom.core.events.provisioning.TenantProvisioningEventType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Orchestrates tenant provisioning across the tenant-aware services.
 *
 * <ol>
 *     <li>{@link #start}: tenant becomes PROVISIONING, one PENDING row per service, and
 *     {@code TENANT_PROVISIONING_REQUESTED} goes out through the outbox.</li>
 *     <li>Every service replies on {@code tenant.provisioning.status}.</li>
 *     <li>All services COMPLETED: the tenant becomes ACTIVE and its admin user is created.</li>
 *     <li>Any service FAILED, or did not reply within the timeout: the tenant becomes PROVISIONING_FAILED and
 *     {@code TENANT_DEPROVISIONING_REQUESTED} is sent as compensation. Approving the tenant again retries.</li>
 * </ol>
 * Each attempt has its own {@code provisioningId}; replies to an older attempt are ignored. Every state change
 * runs under a row lock on the tenant, so replies, approvals and the timeout job never race.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantProvisioningSaga {
    static final String SOURCE = "auth";
    private static final String AGGREGATE_TYPE = "Tenant";

    private final TenantRepository tenantRepository;
    private final ProvisionRepository provisionRepository;
    private final UserRepository userRepository;
    private final OutboxService outboxService;

    /** Starts a new provisioning attempt. Runs inside the caller's transaction, which must hold the tenant lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void start(Tenant tenant) {
        String provisioningId = UUID.randomUUID().toString();
        tenant.setStatus(TenantStatus.PROVISIONING);
        tenant.setProvisioningId(provisioningId);
        tenantRepository.save(tenant);

        Map<ServiceType, Provision> existing = provisionsByService(tenant.getId());
        List<Provision> rows = Arrays.stream(ServiceType.values())
                .map(service -> {
                    Provision row = existing.getOrDefault(service,
                            Provision.builder().tenantId(tenant.getId()).serviceType(service).build());
                    row.setState(ProvisionState.PENDING);
                    row.setProvisioningId(provisioningId);
                    row.setFailureReason(null);
                    return row;
                })
                .toList();
        provisionRepository.saveAll(rows);

        publish(tenant, TenantProvisioningEventType.TENANT_PROVISIONING_REQUESTED);
        log.info("Provisioning of tenant {} started (provisioningId {})", tenant.getId(), provisioningId);
    }

    @Transactional
    public void onServiceStatus(ServiceProvisioningStatusEvent event) {
        Tenant tenant = tenantRepository.findByIdForUpdate(event.tenantId()).orElse(null);
        if (tenant == null) {
            log.warn("Ignoring {} for unknown tenant {}", event.eventType(), event.tenantId());
            return;
        }
        if (!Objects.equals(event.provisioningId(), tenant.getProvisioningId())) {
            log.info("Ignoring stale {} from {} for tenant {} (attempt {}, current {})", event.eventType(),
                    event.service(), tenant.getId(), event.provisioningId(), tenant.getProvisioningId());
            return;
        }

        Map<ServiceType, Provision> rows = provisionsByService(tenant.getId());
        Provision row = rows.get(event.service());
        if (row == null) {
            log.warn("Ignoring {} from unexpected service {} for tenant {}", event.eventType(), event.service(), tenant.getId());
            return;
        }

        switch (event.eventType()) {
            case SERVICE_PROVISIONED -> {
                // Only a PENDING row may complete. If the saga already failed, the deprovision request that
                // follows on the same partition will clean this service up.
                if (row.getState() == ProvisionState.PENDING) {
                    row.setState(ProvisionState.COMPLETED);
                    activateIfComplete(tenant, rows);
                }
            }
            case SERVICE_PROVISIONING_FAILED -> {
                if (row.getState() == ProvisionState.PENDING) {
                    row.setState(ProvisionState.FAILED);
                    row.setFailureReason(truncate(event.failureReason()));
                    failAndCompensate(tenant, rows);
                }
            }
            case SERVICE_DEPROVISIONED -> {
                if (row.getState() == ProvisionState.ROLLING_BACK) {
                    row.setState(ProvisionState.ROLLED_BACK);
                }
            }
            case SERVICE_DEPROVISIONING_FAILED -> {
                if (row.getState() == ProvisionState.ROLLING_BACK) {
                    row.setState(ProvisionState.ROLLBACK_FAILED);
                    row.setFailureReason(truncate(event.failureReason()));
                    log.error("Rollback of tenant {} failed in {}: {}. Manual cleanup needed.",
                            tenant.getId(), event.service(), event.failureReason());
                }
            }
        }
        provisionRepository.save(row);
    }

    /** Fails the current attempt of a tenant if some services did not reply within {@code timeout}. */
    @Transactional
    public void timeOutIfStalled(String tenantId, Duration timeout) {
        Tenant tenant = tenantRepository.findByIdForUpdate(tenantId).orElse(null);
        if (tenant == null || tenant.getStatus() != TenantStatus.PROVISIONING) {
            return;
        }

        LocalDateTime cutoff = LocalDateTime.now().minus(timeout);
        Map<ServiceType, Provision> rows = provisionsByService(tenantId);
        List<Provision> stalled = rows.values().stream()
                .filter(row -> row.getState() == ProvisionState.PENDING && row.getUpdatedAt().isBefore(cutoff))
                .toList();
        if (stalled.isEmpty()) {
            return;
        }

        stalled.forEach(row -> {
            row.setState(ProvisionState.FAILED);
            row.setFailureReason("No reply from " + row.getServiceType() + " within " + timeout);
        });
        log.warn("Provisioning of tenant {} timed out waiting for {}", tenantId,
                stalled.stream().map(Provision::getServiceType).toList());
        failAndCompensate(tenant, rows);
        provisionRepository.saveAll(stalled);
    }

    private void activateIfComplete(Tenant tenant, Map<ServiceType, Provision> rows) {
        boolean allCompleted = rows.size() == ServiceType.values().length
                && rows.values().stream().allMatch(row -> row.getState() == ProvisionState.COMPLETED);
        if (tenant.getStatus() != TenantStatus.PROVISIONING || !allCompleted) {
            return;
        }

        tenant.setStatus(TenantStatus.ACTIVE);
        tenantRepository.save(tenant);
        createAdminUserIfAbsent(tenant);
        log.info("Tenant {} provisioned in all services and is now ACTIVE", tenant.getId());
    }

    private void failAndCompensate(Tenant tenant, Map<ServiceType, Provision> rows) {
        if (tenant.getStatus() != TenantStatus.PROVISIONING) {
            return;
        }

        tenant.setStatus(TenantStatus.PROVISIONING_FAILED);
        tenantRepository.save(tenant);

        // The failed service already cleaned up its partial work. Every other service is asked to undo its work,
        // including any still PENDING: the request reaches them after the provisioning request.
        rows.values().stream()
                .filter(row -> row.getState() != ProvisionState.FAILED)
                .forEach(row -> row.setState(ProvisionState.ROLLING_BACK));
        provisionRepository.saveAll(rows.values());

        publish(tenant, TenantProvisioningEventType.TENANT_DEPROVISIONING_REQUESTED);
        log.warn("Provisioning of tenant {} failed; compensation requested", tenant.getId());
    }

    private void publish(Tenant tenant, TenantProvisioningEventType type) {
        TenantProvisioningEvent event = TenantProvisioningEvent.of(type, SOURCE, tenant.getId(),
                tenant.getProvisioningId(), tenant.getCompanyCode(), tenant.getCompanyName());
        outboxService.enqueue(AGGREGATE_TYPE, KafkaTopics.TENANT_PROVISIONING, type.name(), event);
    }

    private void createAdminUserIfAbsent(Tenant tenant) {
        if (userRepository.findByTenantAndUsername(tenant, tenant.getAdminUsername()).isPresent()) {
            return;
        }
        userRepository.save(User.builder()
                .tenant(tenant)
                .username(tenant.getAdminUsername())
                .email(tenant.getAdminEmail())
                .password(tenant.getAdminPassword())
                .firstName(tenant.getAdminFirstName())
                .lastName(tenant.getAdminLastName())
                .role(UserRole.ROLE_TENANT_ADMIN)
                .build());
    }

    private Map<ServiceType, Provision> provisionsByService(String tenantId) {
        return provisionRepository.findByTenantId(tenantId).stream()
                .collect(Collectors.toMap(Provision::getServiceType, Function.identity()));
    }

    private static String truncate(String reason) {
        if (reason == null) {
            return null;
        }
        return reason.length() > 1000 ? reason.substring(0, 1000) : reason;
    }
}
