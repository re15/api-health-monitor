package com.healthmonitor.incident;

import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface IncidentRepository extends JpaRepository<Incident, Long> {

    Optional<Incident> findByMonitorIdAndResolvedAtIsNull(Long monitorId);

    List<Incident> findByMonitorIdOrderByStartedAtDesc(Long monitorId, Pageable pageable);

    @Query("select i from Incident i join fetch i.monitor m where m.owner.id = :ownerId order by i.startedAt desc")
    List<Incident> findRecentForOwner(@Param("ownerId") Long ownerId, Pageable pageable);

    @Query("select i from Incident i join fetch i.monitor m where m.owner.id = :ownerId and m.publicVisible = true "
            + "order by i.startedAt desc")
    List<Incident> findRecentPublicForOwner(@Param("ownerId") Long ownerId, Pageable pageable);

    @Query("select count(i) from Incident i where i.monitor.owner.id = :ownerId and i.resolvedAt is null")
    long countOpenForOwner(@Param("ownerId") Long ownerId);
}
