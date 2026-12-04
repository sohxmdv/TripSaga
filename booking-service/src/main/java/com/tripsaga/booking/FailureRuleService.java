package com.tripsaga.booking;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class FailureRuleService {

    private final FailureRuleRepository repository;

    public FailureRuleService(FailureRuleRepository repository) {
        this.repository = repository;
    }

    public List<FailureRule> findAll() {
        return repository.findAllByOrderByTypeAscTargetIdAsc();
    }

    /**
     * Creates the rule the first time and switches it on or off. synchronized: one booking-service
     * instance, so this is enough to avoid two rows for the same rule.
     */
    @Transactional
    public synchronized FailureRule set(FailureRuleType type, Long targetId, boolean enabled, String by) {
        if (type == null) {
            throw new BadRequestException("type is required: FLIGHT, HOTEL, PAYMENT_DECLINE or AFTER_PAYMENT");
        }
        if (type.needsTarget() && (targetId == null || targetId <= 0)) {
            throw new BadRequestException("targetId (a " + type.name().toLowerCase() + " id) is required for " + type);
        }
        if (!type.needsTarget() && targetId != null) {
            throw new BadRequestException("targetId must be left out for " + type);
        }
        Optional<FailureRule> existing = type.needsTarget()
                ? repository.findByTypeAndTargetId(type, targetId)
                : repository.findByTypeAndTargetIdIsNull(type);
        FailureRule rule = existing.orElseGet(() -> new FailureRule(type, targetId));
        rule.set(enabled, by);
        return repository.save(rule);
    }

    /** "Reset all": removes every rule, so nothing fails on purpose any more. */
    @Transactional
    public synchronized void resetAll() {
        repository.deleteAllInBatch();
    }

    /** The enabled rules at this moment; a booking uses one snapshot for its whole run. */
    public ActiveRules snapshot() {
        return new ActiveRules(repository.findByEnabledTrue());
    }

    public record ActiveRules(List<FailureRule> rules) {

        Optional<FailureRule> match(FailureRuleType type, Long targetId) {
            return rules.stream()
                    .filter(r -> r.getType() == type
                            && (!type.needsTarget() || (r.getTargetId() != null && r.getTargetId().equals(targetId))))
                    .findFirst();
        }
    }
}
