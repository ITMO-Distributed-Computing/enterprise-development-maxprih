package ru.maxprih.bookstore.messaging;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import ru.maxprih.bookstore.model.OutboxEvent;
import ru.maxprih.bookstore.repository.OutboxEventRepository;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    @Mock
    private OutboxEventRepository outboxEventRepository;

    @Mock
    private BookEventPublisher eventPublisher;

    private OutboxRelay outboxRelay;

    @BeforeEach
    void setUp() {
        outboxRelay = new OutboxRelay(outboxEventRepository, eventPublisher, new NoOpTransactionManager(), 50);
    }

    @Test
    void publishPending_marksEventsPublishedAfterConfirm() {
        OutboxEvent event = new OutboxEvent();
        event.setId(UUID.randomUUID());
        when(outboxEventRepository.lockUnpublished(50)).thenReturn(List.of(event));

        outboxRelay.publishPending();

        verify(eventPublisher).publish(event);
        assertThat(event.getPublishedAt()).isNotNull();
    }

    @Test
    void publishPending_keepsEventUnpublishedWhenBrokerRejects() {
        OutboxEvent event = new OutboxEvent();
        event.setId(UUID.randomUUID());
        when(outboxEventRepository.lockUnpublished(50)).thenReturn(List.of(event));
        doThrow(new IllegalStateException("nack")).when(eventPublisher).publish(event);

        outboxRelay.publishPending();

        assertThat(event.getPublishedAt()).isNull();
    }

    private static final class NoOpTransactionManager implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) throws TransactionException {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) throws TransactionException {
        }

        @Override
        public void rollback(TransactionStatus status) throws TransactionException {
        }
    }
}
