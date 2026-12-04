package com.tripsaga.booking;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BookingRepository extends JpaRepository<Booking, Long> {

    List<Booking> findAllByOrderByIdDesc();

    List<Booking> findByOwnerIdOrderByIdDesc(Long ownerId);

    Optional<Booking> findByIdAndOwnerId(Long id, Long ownerId);
}
