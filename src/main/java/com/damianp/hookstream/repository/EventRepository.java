package com.damianp.hookstream.repository;

import com.damianp.hookstream.domain.Event;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface EventRepository extends JpaRepository<Event, UUID> {

    Optional<Event> findByIdempotencyKey(String idempotencyKey);
}
