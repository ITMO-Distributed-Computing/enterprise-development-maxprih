package ru.maxprih.bookstore.messaging;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import ru.maxprih.bookstore.config.RabbitMQConfig;
import ru.maxprih.bookstore.dto.BookEvent;
import ru.maxprih.bookstore.model.OutboxEvent;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookEventPublisher {

    private static final long CONFIRM_TIMEOUT_SECONDS = 5;

    private final RabbitTemplate rabbitTemplate;
    private final ObjectMapper objectMapper;

    public void publish(OutboxEvent event) {
        BookEvent payload = readPayload(event);
        String routingKey = "book." + payload.eventType().name().toLowerCase();
        CorrelationData correlation = new CorrelationData(event.getId().toString());
        log.info("Publishing event [{}] for book id={}", routingKey, payload.id());
        rabbitTemplate.convertAndSend(RabbitMQConfig.EXCHANGE_NAME, routingKey, payload, message -> {
            message.getMessageProperties().setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            return message;
        }, correlation);
        waitForConfirm(correlation);
    }

    private BookEvent readPayload(OutboxEvent event) {
        try {
            return objectMapper.readValue(event.getPayload(), BookEvent.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot read outbox payload " + event.getId(), e);
        }
    }

    private void waitForConfirm(CorrelationData correlation) {
        try {
            CorrelationData.Confirm confirm = correlation.getFuture().get(CONFIRM_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (confirm == null || !confirm.isAck() || correlation.getReturned() != null) {
                throw new IllegalStateException("Broker did not accept event " + correlation.getId());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for broker confirm", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new IllegalStateException("Broker did not confirm event " + correlation.getId(), e);
        }
    }
}
