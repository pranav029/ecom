package com.ecom.provision.messaging;

import com.ecom.core.events.provisioning.ServiceProvisioningEventType;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import com.ecom.core.events.provisioning.ServiceType;
import com.ecom.core.events.provisioning.TenantProvisioningEvent;
import com.ecom.core.events.provisioning.TenantProvisioningEventType;
import com.ecom.provision.exception.TenantProvisioningException;
import com.ecom.provision.service.ProvisionService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class TenantProvisioningListenerTest {
    private final ProvisionService provisionService = mock(ProvisionService.class);
    private final ProvisioningStatusPublisher publisher = mock(ProvisioningStatusPublisher.class);
    private final TenantProvisioningListener listener =
            new TenantProvisioningListener(provisionService, publisher, ServiceType.INVENTORY, "inventory");

    @Test
    void provisionsAndRepliesSuccess() {
        listener.onTenantProvisioningEvent(request(TenantProvisioningEventType.TENANT_PROVISIONING_REQUESTED));

        verify(provisionService).provisionTenant("tenant-1");
        ServiceProvisioningStatusEvent reply = capturedReply();
        assertThat(reply.eventType()).isEqualTo(ServiceProvisioningEventType.SERVICE_PROVISIONED);
        assertThat(reply.service()).isEqualTo(ServiceType.INVENTORY);
        assertThat(reply.provisioningId()).isEqualTo("attempt-1");
        assertThat(reply.source()).isEqualTo("inventory");
    }

    @Test
    void repliesFailureWhenProvisioningFails() {
        doThrow(new TenantProvisioningException("migration failed")).when(provisionService).provisionTenant("tenant-1");

        listener.onTenantProvisioningEvent(request(TenantProvisioningEventType.TENANT_PROVISIONING_REQUESTED));

        ServiceProvisioningStatusEvent reply = capturedReply();
        assertThat(reply.eventType()).isEqualTo(ServiceProvisioningEventType.SERVICE_PROVISIONING_FAILED);
        assertThat(reply.failureReason()).isEqualTo("migration failed");
    }

    @Test
    void deprovisionsOnCompensationRequest() {
        listener.onTenantProvisioningEvent(request(TenantProvisioningEventType.TENANT_DEPROVISIONING_REQUESTED));

        verify(provisionService).deprovisionTenant("tenant-1");
        assertThat(capturedReply().eventType()).isEqualTo(ServiceProvisioningEventType.SERVICE_DEPROVISIONED);
    }

    @Test
    void publishFailurePropagatesSoTheRecordIsRetried() {
        doThrow(new IllegalStateException("broker down")).when(publisher).publish(any());

        assertThatThrownBy(() -> listener.onTenantProvisioningEvent(
                request(TenantProvisioningEventType.TENANT_PROVISIONING_REQUESTED)))
                .isInstanceOf(IllegalStateException.class);
    }

    private static TenantProvisioningEvent request(TenantProvisioningEventType type) {
        return TenantProvisioningEvent.of(type, "auth", "tenant-1", "attempt-1", "ACME", "Acme Inc");
    }

    private ServiceProvisioningStatusEvent capturedReply() {
        ArgumentCaptor<ServiceProvisioningStatusEvent> captor = ArgumentCaptor.forClass(ServiceProvisioningStatusEvent.class);
        verify(publisher).publish(captor.capture());
        return captor.getValue();
    }
}
