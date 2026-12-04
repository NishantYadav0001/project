package com.ticketbooking.application.service;

import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

public interface SeatStreamService {

    SseEmitter subscribe(Long eventId);

    void broadcast(Long eventId, Object payload);
}
