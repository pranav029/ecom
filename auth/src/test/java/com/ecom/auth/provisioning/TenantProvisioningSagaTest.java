package com.ecom.auth.provisioning;

import com.ecom.auth.entities.Provision;
import com.ecom.auth.entities.ProvisionState;
import com.ecom.auth.entities.Tenant;
import com.ecom.auth.entities.TenantStatus;
import com.ecom.auth.entities.User;
import com.ecom.auth.outbox.OutboxService;
import com.ecom.auth.repositories.ProvisionRepository;
import com.ecom.auth.repositories.TenantRepository;
import com.ecom.auth.repositories.UserRepository;
import com.ecom.core.constants.KafkaTopics;
import com.ecom.core.events.IntegrationEvent;
import com.ecom.core.events.provisioning.ServiceProvisioningEventType;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import com.ecom.core.events.provisioning.ServiceType;
import com.ecom.core.events.provisioning.TenantProvisioningEvent;
import com.ecom.core.events.provisioning.TenantProvisioningEventType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class TenantProvisioningSagaTest {
    private static final String TENANT_ID = "3f2c9a52-1d4e-4b7a-9c0e-5a1b2c3d4e5f";

    private final TenantRepository tenantRepository = mock(TenantRepository.class);
    private final ProvisionRepository provisionRepository = mock(ProvisionRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final OutboxService outboxService = mock(OutboxService.class);
    private final TenantProvisioningSaga saga =
            new TenantProvisioningSaga(tenantRepository, provisionRepository, userRepository, outboxService);

    /** Stands in for the provision table. */
    private final List<Provision> rows = new ArrayList<>();
    private Tenant tenant;

    @BeforeEach
    void setUp() {
        tenant = new Tenant();
        tenant.setId(TENANT_ID);
        tenant.setCompanyName("Acme Inc");
        tenant.setCompanyCode("ACME");
        tenant.setStatus(TenantStatus.PENDING);
        tenant.setAdminUsername("admin");

        when(tenantRepository.findByIdForUpdate(TENANT_ID)).thenReturn(Optional.of(tenant));
        when(provisionRepository.findByTenantId(TENANT_ID)).thenAnswer(inv -> List.copyOf(rows));
        when(provisionRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<Provision> saved = inv.getArgument(0);
            List<Provision> result = new ArrayList<>();
            saved.forEach(row -> {
                if (rows.stream().noneMatch(existing -> existing == row)) {
                    rows.add(row);
                }
                result.add(row);
            });
            return result;
        });
        when(userRepository.findByTenantAndUsername(any(), anyString())).thenReturn(Optional.empty());
    }

    @Test
    void startCreatesPendingRowPerServiceAndPublishesRequest() {
        saga.start(tenant);

        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.PROVISIONING);
        assertThat(tenant.getProvisioningId()).isNotBlank();
        assertThat(rows).extracting(Provision::getServiceType).containsExactlyInAnyOrder(ServiceType.values());
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.getState()).isEqualTo(ProvisionState.PENDING);
            assertThat(row.getProvisioningId()).isEqualTo(tenant.getProvisioningId());
        });

        TenantProvisioningEvent event = (TenantProvisioningEvent) lastPublished();
        assertThat(event.eventType()).isEqualTo(TenantProvisioningEventType.TENANT_PROVISIONING_REQUESTED);
        assertThat(event.tenantId()).isEqualTo(TENANT_ID);
        assertThat(event.provisioningId()).isEqualTo(tenant.getProvisioningId());
    }

    @Test
    void tenantBecomesActiveOnlyWhenEveryServiceCompleted() {
        saga.start(tenant);

        saga.onServiceStatus(reply(ServiceType.PRODUCT, ServiceProvisioningEventType.SERVICE_PROVISIONED));
        saga.onServiceStatus(reply(ServiceType.INVENTORY, ServiceProvisioningEventType.SERVICE_PROVISIONED));
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.PROVISIONING);
        verify(userRepository, never()).save(any());

        saga.onServiceStatus(reply(ServiceType.ORDER, ServiceProvisioningEventType.SERVICE_PROVISIONED));

        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(rows).allMatch(row -> row.getState() == ProvisionState.COMPLETED);
        verify(userRepository).save(any(User.class));
    }

    @Test
    void duplicateReplyIsHarmless() {
        saga.start(tenant);
        ServiceProvisioningStatusEvent reply = reply(ServiceType.PRODUCT, ServiceProvisioningEventType.SERVICE_PROVISIONED);

        saga.onServiceStatus(reply);
        saga.onServiceStatus(reply);

        assertThat(row(ServiceType.PRODUCT).getState()).isEqualTo(ProvisionState.COMPLETED);
        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.PROVISIONING);
    }

    @Test
    void failureMarksTenantFailedAndRequestsCompensationOnce() {
        saga.start(tenant);
        saga.onServiceStatus(reply(ServiceType.PRODUCT, ServiceProvisioningEventType.SERVICE_PROVISIONED));

        saga.onServiceStatus(failure(ServiceType.INVENTORY, "migration failed"));
        saga.onServiceStatus(failure(ServiceType.ORDER, "also failed"));

        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.PROVISIONING_FAILED);
        assertThat(row(ServiceType.INVENTORY).getState()).isEqualTo(ProvisionState.FAILED);
        assertThat(row(ServiceType.INVENTORY).getFailureReason()).isEqualTo("migration failed");
        assertThat(row(ServiceType.PRODUCT).getState()).isEqualTo(ProvisionState.ROLLING_BACK);
        // ORDER was still pending, so it is asked to roll back; its late failure reply changes nothing.
        assertThat(row(ServiceType.ORDER).getState()).isEqualTo(ProvisionState.ROLLING_BACK);

        List<IntegrationEvent> published = allPublished();
        assertThat(published).hasSize(2);
        assertThat(((TenantProvisioningEvent) published.get(1)).eventType())
                .isEqualTo(TenantProvisioningEventType.TENANT_DEPROVISIONING_REQUESTED);

        saga.onServiceStatus(reply(ServiceType.PRODUCT, ServiceProvisioningEventType.SERVICE_DEPROVISIONED));
        assertThat(row(ServiceType.PRODUCT).getState()).isEqualTo(ProvisionState.ROLLED_BACK);
    }

    @Test
    void repliesFromAnOlderAttemptAreIgnored() {
        saga.start(tenant);
        String firstAttempt = tenant.getProvisioningId();
        saga.onServiceStatus(failure(ServiceType.PRODUCT, "boom"));

        tenant.setStatus(TenantStatus.PROVISIONING_FAILED);
        saga.start(tenant); // retry
        assertThat(tenant.getProvisioningId()).isNotEqualTo(firstAttempt);
        assertThat(rows).allMatch(row -> row.getState() == ProvisionState.PENDING);

        saga.onServiceStatus(new ServiceProvisioningStatusEvent(UUID.randomUUID(),
                ServiceProvisioningEventType.SERVICE_DEPROVISIONED, 1, Instant.now(), "inventory", TENANT_ID,
                firstAttempt, ServiceType.INVENTORY, null));

        assertThat(row(ServiceType.INVENTORY).getState()).isEqualTo(ProvisionState.PENDING);
    }

    @Test
    void stalledAttemptTimesOutAndCompensates() {
        saga.start(tenant);
        saga.onServiceStatus(reply(ServiceType.PRODUCT, ServiceProvisioningEventType.SERVICE_PROVISIONED));
        rows.forEach(row -> row.setUpdatedAt(LocalDateTime.now().minusHours(1)));

        saga.timeOutIfStalled(TENANT_ID, Duration.ofMinutes(10));

        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.PROVISIONING_FAILED);
        assertThat(row(ServiceType.INVENTORY).getState()).isEqualTo(ProvisionState.FAILED);
        assertThat(row(ServiceType.ORDER).getState()).isEqualTo(ProvisionState.FAILED);
        assertThat(row(ServiceType.PRODUCT).getState()).isEqualTo(ProvisionState.ROLLING_BACK);
        assertThat(((TenantProvisioningEvent) lastPublished()).eventType())
                .isEqualTo(TenantProvisioningEventType.TENANT_DEPROVISIONING_REQUESTED);
    }

    @Test
    void recentPendingRowsDoNotTimeOut() {
        saga.start(tenant);
        rows.forEach(row -> row.setUpdatedAt(LocalDateTime.now()));

        saga.timeOutIfStalled(TENANT_ID, Duration.ofMinutes(10));

        assertThat(tenant.getStatus()).isEqualTo(TenantStatus.PROVISIONING);
    }

    private ServiceProvisioningStatusEvent reply(ServiceType service, ServiceProvisioningEventType type) {
        return new ServiceProvisioningStatusEvent(UUID.randomUUID(), type, 1, Instant.now(),
                service.name().toLowerCase(), TENANT_ID, tenant.getProvisioningId(), service, null);
    }

    private ServiceProvisioningStatusEvent failure(ServiceType service, String reason) {
        return new ServiceProvisioningStatusEvent(UUID.randomUUID(), ServiceProvisioningEventType.SERVICE_PROVISIONING_FAILED,
                1, Instant.now(), service.name().toLowerCase(), TENANT_ID, tenant.getProvisioningId(), service, reason);
    }

    private Provision row(ServiceType service) {
        return rows.stream().filter(row -> row.getServiceType() == service).findFirst().orElseThrow();
    }

    private List<IntegrationEvent> allPublished() {
        ArgumentCaptor<IntegrationEvent> captor = ArgumentCaptor.forClass(IntegrationEvent.class);
        verify(outboxService, atLeastOnce()).enqueue(eq("Tenant"), eq(KafkaTopics.TENANT_PROVISIONING), anyString(), captor.capture());
        return captor.getAllValues();
    }

    private IntegrationEvent lastPublished() {
        List<IntegrationEvent> all = allPublished();
        return all.getLast();
    }
}
