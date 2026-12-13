package com.healthmonitor.monitor;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MonitorRepository extends JpaRepository<Monitor, Long> {

    List<Monitor> findByOwnerIdOrderByNameAsc(Long ownerId);

    List<Monitor> findByOwnerIdAndPublicVisibleTrueOrderByNameAsc(Long ownerId);

    Optional<Monitor> findByIdAndOwnerId(Long id, Long ownerId);

    long countByOwnerId(Long ownerId);

    /** Row lock so a scheduled check and a manual "check now" cannot update the same monitor at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Monitor m where m.id = :id")
    Optional<Monitor> findLockedById(@Param("id") Long id);
}
