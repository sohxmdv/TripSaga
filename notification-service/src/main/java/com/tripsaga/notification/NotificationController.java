package com.tripsaga.notification;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/notifications")
public class NotificationController {

    private final NotificationRepository repository;

    public NotificationController(NotificationRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public List<Notification> list(@RequestParam(required = false) Long bookingId) {
        if (bookingId != null) {
            return repository.findByBookingIdOrderByCreatedAtDescIdDesc(bookingId);
        }
        return repository.findAllByOrderByCreatedAtDescIdDesc();
    }
}
