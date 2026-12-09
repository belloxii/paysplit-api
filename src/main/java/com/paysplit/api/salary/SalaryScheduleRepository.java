package com.paysplit.api.salary;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalaryScheduleRepository extends JpaRepository<SalaryScheduleEntity, UUID> {
    Optional<SalaryScheduleEntity> findByUserId(UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SalaryScheduleEntity s where s.userId = :userId")
    Optional<SalaryScheduleEntity> findByUserIdForUpdate(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SalaryScheduleEntity s where s.active = true and s.nextPayDate <= :today order by s.nextPayDate asc")
    List<SalaryScheduleEntity> findDueForUpdate(@Param("today") LocalDate today);
}
