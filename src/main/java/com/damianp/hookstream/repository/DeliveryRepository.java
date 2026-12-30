package com.damianp.hookstream.repository;

import com.damianp.hookstream.domain.Delivery;
import com.damianp.hookstream.domain.DeliveryStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

    List<Delivery> findByEventId(UUID eventId);

    Page<Delivery> findByStatus(DeliveryStatus status, Pageable pageable);

    Page<Delivery> findByEndpointId(UUID endpointId, Pageable pageable);

    long countByStatus(DeliveryStatus status);

    @Query("""
            select d from Delivery d
            where d.status = com.damianp.hookstream.domain.DeliveryStatus.RETRY_SCHEDULED
              and d.nextAttemptAt <= :now
            order by d.nextAttemptAt asc
            """)
    List<Delivery> findDueRetries(@Param("now") Instant now, Pageable pageable);

    /**
     * PENDING rows that were not touched since the cutoff. They were either never published to
     * Kafka, lost by the broker, or left behind by a worker that stopped before writing an outcome.
     */
    @Query("""
            select d from Delivery d
            where d.status = com.damianp.hookstream.domain.DeliveryStatus.PENDING
              and d.updatedAt <= :cutoff
            order by d.updatedAt asc
            """)
    List<Delivery> findStalePending(@Param("cutoff") Instant cutoff, Pageable pageable);
}
