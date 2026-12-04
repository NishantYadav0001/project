package com.ticketbooking.event;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ShowRepository extends JpaRepository<Show, Long> {

    Optional<Show> findFirstByEventIdOrderByIdAsc(Long eventId);

    List<Show> findAllByEventIdOrderByStartTimeAscIdAsc(Long eventId);
}
