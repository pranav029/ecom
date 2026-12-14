package com.ecom.auth.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelayJob {
    private final OutboxPublisher outboxPublisher;

    @Scheduled(fixedDelayString = "${outbox.publish-interval:PT1S}")
    public void relay() {
        try {
            int published = outboxPublisher.publishBatch();
            if (published > 0) {
                log.debug("Published {} outbox event(s)", published);
            }
        } catch (RuntimeException e) {
            log.error("Outbox relay run failed", e);
        }
    }

    @Scheduled(cron = "${outbox.cleanup-cron:0 0 3 * * *}")
    public void cleanup() {
        int deleted = outboxPublisher.deletePublishedEvents();
        log.info("Deleted {} published outbox event(s)", deleted);
    }
}
