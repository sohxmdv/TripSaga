package com.tripsaga.booking;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.List;

/** ADMIN only: AuthInterceptor returns 401/403 for every /admin path before any of this runs. */
@RestController
public class AdminController {

    private final FailureRuleService rules;
    private final BookingSagaOrchestrator orchestrator;

    public AdminController(FailureRuleService rules, BookingSagaOrchestrator orchestrator) {
        this.rules = rules;
        this.orchestrator = orchestrator;
    }

    public record RuleRequest(FailureRuleType type, Long targetId, Boolean enabled) {
    }

    public record RuleResponse(Long id, FailureRuleType type, Long targetId, boolean enabled, String description,
                               String updatedBy, LocalDateTime updatedAt) {
        static RuleResponse from(FailureRule r) {
            return new RuleResponse(r.getId(), r.getType(), r.getTargetId(), r.isEnabled(), r.describe(),
                    r.getUpdatedBy(), r.getUpdatedAt());
        }
    }

    @GetMapping("/admin/failure-rules")
    public List<RuleResponse> listRules() {
        return rules.findAll().stream().map(RuleResponse::from).toList();
    }

    /** Switch one rule on or off; it is created the first time. */
    @PutMapping("/admin/failure-rules")
    public RuleResponse setRule(@RequestBody RuleRequest request, CurrentUser admin) {
        if (request == null || request.enabled() == null) {
            throw new BadRequestException("type and enabled are required");
        }
        return RuleResponse.from(rules.set(request.type(), request.targetId(), request.enabled(), admin.username()));
    }

    /** Reset all: every rule is removed. */
    @DeleteMapping("/admin/failure-rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetAll() {
        rules.resetAll();
    }

    @GetMapping("/admin/bookings")
    public List<BookingResponse> allBookings() {
        return orchestrator.findAll().stream().map(b -> BookingResponse.from(b, true)).toList();
    }

    @GetMapping("/admin/bookings/{id}")
    public BookingResponse anyBooking(@PathVariable Long id) {
        return BookingResponse.from(orchestrator.findById(id), true);
    }
}
