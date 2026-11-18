package ru.maxprih.cartservice.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitMQConfigTest {

    private final RabbitMQConfig config = new RabbitMQConfig();

    @Test
    void bookEventsQueueIsQuorumWithDeliveryLimitAndDeadLetter() {
        Queue queue = config.bookEventsQueue();

        assertThat(queue.getName()).isEqualTo(RabbitMQConfig.QUEUE_NAME);
        assertThat(queue.getArguments())
                .containsEntry("x-queue-type", "quorum")
                .containsEntry("x-delivery-limit", RabbitMQConfig.DELIVERY_LIMIT)
                .containsEntry("x-quorum-initial-group-size", 3)
                .containsEntry("x-dead-letter-exchange", "")
                .containsEntry("x-dead-letter-routing-key", RabbitMQConfig.DLQ_NAME);
    }

    @Test
    void deadLetterQueueIsQuorum() {
        Queue queue = config.deadLetterQueue();

        assertThat(queue.getName()).isEqualTo(RabbitMQConfig.DLQ_NAME);
        assertThat(queue.getArguments())
                .containsEntry("x-queue-type", "quorum")
                .containsEntry("x-quorum-initial-group-size", 3);
    }
}
