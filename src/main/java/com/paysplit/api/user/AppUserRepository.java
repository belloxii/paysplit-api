package com.paysplit.api.user;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface AppUserRepository extends JpaRepository<AppUser, UUID> {
    Optional<AppUser> findByEmailIgnoreCase(String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select user from AppUser user where lower(user.email) = lower(:email)")
    Optional<AppUser> findByEmailIgnoreCaseForUpdate(@Param("email") String email);

    boolean existsByEmailIgnoreCase(String email);
    long countByRole(String role);
    Page<AppUser> findByEmailContainingIgnoreCaseOrFullNameContainingIgnoreCase(
            String email, String fullName, Pageable pageable);

    @Query("""
            select u from AppUser u
            where u.role <> 'ADMIN'
              and (:query = '' or lower(u.email) like lower(concat('%', :query, '%'))
                   or lower(u.fullName) like lower(concat('%', :query, '%')))
              and (:status = '' or
                   (:status = 'VERIFIED' and exists (
                       select k.id from KycSessionEntity k where k.userId = u.id
                         and k.status = 'APPROVED'
                         and k.createdAt = (select max(k2.createdAt) from KycSessionEntity k2 where k2.userId = u.id)))
                   or (:status = 'UNVERIFIED' and not exists (
                       select k.id from KycSessionEntity k where k.userId = u.id
                         and k.status = 'APPROVED'
                         and k.createdAt = (select max(k2.createdAt) from KycSessionEntity k2 where k2.userId = u.id))))
            order by u.createdAt desc
            """)
    Page<AppUser> searchAdminDirectory(@Param("query") String query,
            @Param("status") String status, Pageable pageable);

}
