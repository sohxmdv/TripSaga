package com.tripsaga.booking;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Best-effort publisher for final booking outcomes. Any broker error is logged at WARN
 * and never alters the booking status or fails the HTTP response.
 */
@Component
public class BookingEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(BookingEventPublisher.class);

    private final RabbitTemplate rabbitTemplate;

    public BookingEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(Booking booking) {
        if (booking == null || (booking.getStatus() != BookingStatus.CONFIRMED && booking.getStatus() != BookingStatus.FAILED)) {
            return;
        }
        String routingKey = booking.getStatus() == BookingStatus.CONFIRMED ? "booking.confirmed" : "booking.failed";
        String owner = booking.getOwnerUsername() != null ? booking.getOwnerUsername()
                : (booking.getOwnerId() != null ? String.valueOf(booking.getOwnerId()) : "unknown");
        String message = booking.getStatus() == BookingStatus.CONFIRMED
                ? "Booking confirmed"
                : BookingResponse.from(booking, false).failureReason();

        BookingEvent event = new BookingEvent(
                booking.getId(),
                owner,
                booking.getStatus().name(),
                booking.getTotalAmount(),
                booking.getFlightId(),
                booking.getHotelId(),
                message,
                Instant.now().toString());

        try {
            rabbitTemplate.convertAndSend(RabbitConfig.EVENTS_EXCHANGE, routingKey, event);
            log.info("Booking {}: published {} event", booking.getId(), routingKey);
        } catch (Exception e) {
            log.warn("Booking {}: failed to publish {} event (best-effort, booking status unchanged): {}",
                    booking.getId(), routingKey, e.getMessage());
        }
    }
}
