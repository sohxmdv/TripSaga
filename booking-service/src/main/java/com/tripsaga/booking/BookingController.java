package com.tripsaga.booking;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * The caller's own bookings. Everyone, the admin included, sees only their own here; the admin
 * sees all bookings under /admin/bookings. Someone else's booking id is a 404, so ids do not leak.
 */
@RestController
public class BookingController {

    private final BookingSagaOrchestrator orchestrator;

    public BookingController(BookingSagaOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    /**
     * 201 whenever a booking was created, whether it ended CONFIRMED or FAILED: the outcome is in
     * the body. 400/404/503 mean no booking was created.
     */
    @PostMapping("/bookings")
    @ResponseStatus(HttpStatus.CREATED)
    public BookingResponse create(@RequestBody BookingRequest request, CurrentUser user) {
        return BookingResponse.from(orchestrator.book(request, user), user.isAdmin());
    }

    @GetMapping("/bookings")
    public List<BookingResponse> list(CurrentUser user) {
        return orchestrator.findOwnedBy(user).stream().map(b -> BookingResponse.from(b, user.isAdmin())).toList();
    }

    @GetMapping("/bookings/{id}")
    public BookingResponse get(@PathVariable Long id, CurrentUser user) {
        return BookingResponse.from(orchestrator.findOwned(id, user), user.isAdmin());
    }
}
