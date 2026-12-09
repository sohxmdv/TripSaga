package com.tripsaga.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

@Component
public class BookingEventListener {

    private static final Logger log = LoggerFactory.getLogger(BookingEventListener.class);

    private final NotificationRepository repository;

    public BookingEventListener(NotificationRepository repository) {
        this.repository = repository;
    }

    @RabbitListener(queues = NotificationRabbitConfig.QUEUE)
    public void onBookingEvent(BookingEvent event) {
        if (event == null || event.bookingId() == null || event.status() == null) {
            log.warn("Ignoring malformed booking event: {}", event);
            return;
        }
        String type = event.status();
        if (repository.existsByBookingIdAndType(event.bookingId(), type)) {
            log.info("Duplicate {} event for booking {}, skipping", type, event.bookingId());
            return;
        }
        String owner = event.owner() != null && !event.owner().isBlank() ? event.owner() : "unknown";
        String message = event.message() != null && !event.message().isBlank()
                ? event.message()
                : ("CONFIRMED".equals(type) ? "Booking confirmed" : "Booking failed");
        try {
            repository.save(new Notification(event.bookingId(), owner, type, message));
            log.info("Stored {} notification for booking {}", type, event.bookingId());
        } catch (DataIntegrityViolationException e) {
            log.info("Duplicate {} event for booking {} (concurrent delivery), skipping", type, event.bookingId());
        }
    }
}
