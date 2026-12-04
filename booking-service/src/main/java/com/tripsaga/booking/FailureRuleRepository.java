package com.tripsaga.booking;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FailureRuleRepository extends JpaRepository<FailureRule, Long> {

    Optional<FailureRule> findByTypeAndTargetId(FailureRuleType type, Long targetId);

    Optional<FailureRule> findByTypeAndTargetIdIsNull(FailureRuleType type);

    List<FailureRule> findAllByOrderByTypeAscTargetIdAsc();

    List<FailureRule> findByEnabledTrue();
}
