package com.ecom.auth.outbox;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Relays outbox rows to Kafka. Delivery is at-least-once: a crash between the Kafka ack and the commit
 * re-sends the row, so consumers must be idempotent, and they are.
 */
@Slf4j
@Service
public class OutboxPublisher {
    private static final long SEND_TIMEOUT_SECONDS = 10;
    private static final int MAX_ERROR_LENGTH = 1000;

    private final OutboxEventRepository outboxEventRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final int batchSize;
    private final Duration retention;

    public OutboxPublisher(OutboxEventRepository outboxEventRepository,
                           KafkaTemplate<String, String> kafkaTemplate,
                           @Value("${outbox.batch-size:100}") int batchSize,
                           @Value("${outbox.retention:P7D}") Duration retention) {
        this.outboxEventRepository = outboxEventRepository;
        this.kafkaTemplate = kafkaTemplate;
        this.batchSize = batchSize;
        this.retention = retention;
    }

    /** Publishes one batch in order. Stops at the first failure so events for a tenant are never reordered. */
    @Transactional
    public int publishBatch() {
        List<OutboxEvent> batch = outboxEventRepository.lockUnpublishedBatch(batchSize);
        int published = 0;

        for (OutboxEvent event : batch) {
            try {
                kafkaTemplate.send(event.getTopic(), event.getMessageKey(), event.getPayload())
                        .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                event.setPublishedAt(LocalDateTime.now());
                event.setLastError(null);
                published++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                recordFailure(event, e);
                break;
            } catch (ExecutionException | TimeoutException | RuntimeException e) {
                recordFailure(event, e);
                break;
            }
        }
        return published;
    }

    @Transactional
    public int deletePublishedEvents() {
        return outboxEventRepository.deletePublishedBefore(LocalDateTime.now().minus(retention));
    }

    private void recordFailure(OutboxEvent event, Exception e) {
        event.setAttempts(event.getAttempts() + 1);
        String message = String.valueOf(e.getCause() != null ? e.getCause().getMessage() : e.getMessage());
        event.setLastError(message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) : message);
        log.warn("Publishing outbox event {} ({} for {}) failed, attempt {}: {}",
                event.getId(), event.getEventType(), event.getAggregateId(), event.getAttempts(), message);
    }
}
