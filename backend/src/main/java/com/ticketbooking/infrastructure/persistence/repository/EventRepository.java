package com.ticketbooking.infrastructure.persistence.repository;

import com.ticketbooking.domain.model.Event;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventRepository extends JpaRepository<Event, Long> {
}
