package com.paysplit.api.salary;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalaryScheduleRepository extends JpaRepository<SalaryScheduleEntity, UUID> {
    Optional<SalaryScheduleEntity> findByUserId(UUID userId);
}