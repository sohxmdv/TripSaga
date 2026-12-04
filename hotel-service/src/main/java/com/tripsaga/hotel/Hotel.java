package com.tripsaga.hotel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

@Entity
@Table(name = "hotel")
public class Hotel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String city;

    /** Flat price shown to the user. No check-in/check-out dates in this project's scope. */
    @Column(name = "price_per_night", nullable = false, precision = 10, scale = 2)
    private BigDecimal pricePerNight;

    /**
     * Inactive hotels cannot be reserved (enforced in the reserve UPDATE), but existing
     * reservations can still be released. Existing rows get true when the column is added.
     */
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean active = true;

    /** Inventory counter: goes down on reserve, back up on release. */
    @Column(name = "available_rooms", nullable = false)
    private int availableRooms;

    protected Hotel() {
        // required by JPA
    }

    public Hotel(String name, String city, BigDecimal pricePerNight, int availableRooms) {
        this.name = name;
        this.city = city;
        this.pricePerNight = pricePerNight;
        this.availableRooms = availableRooms;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCity() {
        return city;
    }

    public BigDecimal getPricePerNight() {
        return pricePerNight;
    }

    public int getAvailableRooms() {
        return availableRooms;
    }

    public boolean isActive() {
        return active;
    }
}
