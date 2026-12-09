package com.tripsaga.notification;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    boolean existsByBookingIdAndType(Long bookingId, String type);

    List<Notification> findAllByOrderByCreatedAtDescIdDesc();

    List<Notification> findByBookingIdOrderByCreatedAtDescIdDesc(Long bookingId);
}
