package com.tripsaga.booking;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class BookingEventPublisherTest {

    @Test
    void confirmedBookingPublishesBookingConfirmed() {
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        BookingEventPublisher publisher = new BookingEventPublisher(rabbit);

        Booking booking = new Booking(1L, 2L, new BigDecimal("5000.00"), "1111", PaymentMethod.CARD,
                new CurrentUser(10L, "alice", Role.USER));
        booking.confirm();

        publisher.publish(booking);

        ArgumentCaptor<BookingEvent> captor = ArgumentCaptor.forClass(BookingEvent.class);
        verify(rabbit).convertAndSend(eq(RabbitConfig.EVENTS_EXCHANGE), eq("booking.confirmed"), captor.capture());
        BookingEvent event = captor.getValue();
        assertEquals("CONFIRMED", event.status());
        assertEquals("alice", event.owner());
        assertEquals("Booking confirmed", event.message());
    }

    @Test
    void failedBookingPublishesBookingFailedWithSafeMessage() {
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        BookingEventPublisher publisher = new BookingEventPublisher(rabbit);

        Booking booking = new Booking(1L, 2L, new BigDecimal("5000.00"), "0000", PaymentMethod.CARD,
                new CurrentUser(10L, "alice", Role.USER));
        booking.addStep(StepName.PAYMENT, StepAction.EXECUTE, StepOutcome.FAILED, FailureType.SIMULATED,
                "Simulated payment decline (admin rule: PAYMENT_DECLINE)");
        booking.startCompensation(FailureType.SIMULATED, "Simulated payment decline (admin rule: PAYMENT_DECLINE)");
        booking.fail(true);

        publisher.publish(booking);

        ArgumentCaptor<BookingEvent> captor = ArgumentCaptor.forClass(BookingEvent.class);
        verify(rabbit).convertAndSend(eq(RabbitConfig.EVENTS_EXCHANGE), eq("booking.failed"), captor.capture());
        BookingEvent event = captor.getValue();
        assertEquals("FAILED", event.status());
        assertFalse(event.message().toLowerCase().contains("simulated"));
        assertFalse(event.message().toLowerCase().contains("admin rule"));
    }

    @Test
    void publishFailureDoesNotThrowOrChangeStatus() {
        RabbitTemplate rabbit = mock(RabbitTemplate.class);
        doThrow(new AmqpConnectException(new RuntimeException("broker down")))
                .when(rabbit).convertAndSend(anyString(), anyString(), any(Object.class));
        BookingEventPublisher publisher = new BookingEventPublisher(rabbit);

        Booking booking = new Booking(1L, 2L, new BigDecimal("5000.00"), "1111", PaymentMethod.CARD,
                new CurrentUser(10L, "alice", Role.USER));
        booking.confirm();

        assertDoesNotThrow(() -> publisher.publish(booking));
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
    }
}
