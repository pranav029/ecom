package com.ecom.core.events.provisioning;

import org.junit.jupiter.api.Test;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ProvisioningEventSerializationTest {

    @Test
    void outboxPayloadWrittenWithJsonMapperIsReadByKafkaConsumer() {
        TenantProvisioningEvent event = TenantProvisioningEvent.of(TenantProvisioningEventType.TENANT_PROVISIONING_REQUESTED,
                "auth", "3f2c9a52-1d4e-4b7a-9c0e-5a1b2c3d4e5f", "attempt-1", "ACME", "Acme Inc");

        // The auth outbox stores the payload as a JSON string written by Boot's JsonMapper.
        byte[] payload = JsonMapper.builder().build().writeValueAsString(event).getBytes(StandardCharsets.UTF_8);

        try (var deserializer = new JacksonJsonDeserializer<>(TenantProvisioningEvent.class, false)) {
            assertThat(deserializer.deserialize("tenant.provisioning", payload)).isEqualTo(event);
        }
    }

    @Test
    void statusEventRoundTripsWithoutTypeHeaders() {
        TenantProvisioningEvent request = TenantProvisioningEvent.of(TenantProvisioningEventType.TENANT_PROVISIONING_REQUESTED,
                "auth", "tenant-1", "attempt-1", "ACME", "Acme Inc");
        ServiceProvisioningStatusEvent reply = ServiceProvisioningStatusEvent.replyTo(request,
                ServiceProvisioningEventType.SERVICE_PROVISIONING_FAILED, "product", ServiceType.PRODUCT, "boom");

        try (var serializer = new JacksonJsonSerializer<ServiceProvisioningStatusEvent>().noTypeInfo();
             var deserializer = new JacksonJsonDeserializer<>(ServiceProvisioningStatusEvent.class, false)) {
            byte[] bytes = serializer.serialize("tenant.provisioning.status", reply);
            ServiceProvisioningStatusEvent read = deserializer.deserialize("tenant.provisioning.status", bytes);

            assertThat(read).isEqualTo(reply);
            assertThat(read.provisioningId()).isEqualTo("attempt-1");
            assertThat(read.tenantId()).isEqualTo("tenant-1");
        }
    }
}
