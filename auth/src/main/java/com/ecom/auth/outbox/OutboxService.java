package com.ecom.auth.outbox;

import com.ecom.core.events.IntegrationEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class OutboxService {
    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;

    /**
     * Stores an event for publication. MANDATORY propagation: the event must commit or roll back together
     * with the business change that produced it. The tenant id is used as the Kafka key.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String aggregateType, String topic, String eventType, IntegrationEvent event) {
        OutboxEvent outboxEvent = OutboxEvent.builder()
                .aggregateType(aggregateType)
                .aggregateId(event.tenantId())
                .eventType(eventType)
                .topic(topic)
                .messageKey(event.tenantId())
                .payload(jsonMapper.writeValueAsString(event))
                .attempts(0)
                .build();
        outboxEventRepository.save(outboxEvent);
    }
}
