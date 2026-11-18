package ru.maxprih.bookstore.messaging;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import ru.maxprih.bookstore.model.OutboxEvent;
import ru.maxprih.bookstore.repository.OutboxEventRepository;

import java.time.Instant;
import java.util.List;

@Slf4j
@Component
public class OutboxRelay {

    private final OutboxEventRepository outboxEventRepository;
    private final BookEventPublisher eventPublisher;
    private final TransactionTemplate transactionTemplate;
    private final int batchSize;

    public OutboxRelay(
            OutboxEventRepository outboxEventRepository,
            BookEventPublisher eventPublisher,
            PlatformTransactionManager transactionManager,
            @Value("${outbox.relay.batch-size:50}") int batchSize) {
        this.outboxEventRepository = outboxEventRepository;
        this.eventPublisher = eventPublisher;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${outbox.relay.delay-ms:1000}")
    public void publishPending() {
        try {
            int published = publishBatch();
            if (published > 0) {
                log.info("Published {} outbox events", published);
            }
        } catch (RuntimeException e) {
            log.warn("Outbox publish failed, will retry: {}", e.toString());
        }
    }

    int publishBatch() {
        Integer published = transactionTemplate.execute(status -> {
            List<OutboxEvent> events = outboxEventRepository.lockUnpublished(batchSize);
            for (OutboxEvent event : events) {
                eventPublisher.publish(event);
                event.setPublishedAt(Instant.now());
            }
            return events.size();
        });
        return published == null ? 0 : published;
    }
}
