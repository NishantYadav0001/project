package com.ticketbooking.application.service;

import com.ticketbooking.domain.exception.EventNotFoundException;
import com.ticketbooking.event.EventRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
public class SeatStreamServiceImpl implements SeatStreamService {

    private final Map<Long, List<SseEmitter>> emittersByEvent = new ConcurrentHashMap<>();
    private final EventRepository eventRepository;
    private final Duration emitterTimeout;

    public SeatStreamServiceImpl(
            EventRepository eventRepository,
            @Value("${app.sse.timeout:PT30M}") Duration emitterTimeout
    ) {
        if (emitterTimeout.isNegative() || emitterTimeout.isZero()) {
            throw new IllegalArgumentException("SSE emitter timeout must be positive.");
        }
        this.eventRepository = eventRepository;
        this.emitterTimeout = emitterTimeout;
    }

    @Override
    public SseEmitter subscribe(Long eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new EventNotFoundException("Event " + eventId + " was not found.");
        }

        SseEmitter emitter = new SseEmitter(emitterTimeout.toMillis());
        List<SseEmitter> emitters = emittersByEvent.computeIfAbsent(
                eventId,
                ignored -> new CopyOnWriteArrayList<>()
        );
        emitters.add(emitter);

        Runnable cleanup = () -> removeEmitter(eventId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ignored -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data("connected"));
        } catch (IOException | IllegalStateException exception) {
            cleanup.run();
            emitter.completeWithError(exception);
        }

        return emitter;
    }

    @Override
    public void broadcast(Long eventId, Object payload) {
        List<SseEmitter> emitters = emittersByEvent.get(eventId);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }

        List<SseEmitter> deadEmitters = new ArrayList<>();
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("seat-update")
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (IOException | IllegalStateException exception) {
                deadEmitters.add(emitter);
                emitter.complete();
            }
        }

        if (!deadEmitters.isEmpty()) {
            emittersByEvent.computeIfPresent(eventId, (id, current) -> {
                current.removeAll(deadEmitters);
                return current.isEmpty() ? null : current;
            });
        }
    }

    @Scheduled(fixedRateString = "${app.sse.heartbeat-interval:15000}")
    public void sendHeartbeats() {
        emittersByEvent.forEach((eventId, emitters) -> {
            for (SseEmitter emitter : List.copyOf(emitters)) {
                try {
                    emitter.send(SseEmitter.event().comment("keep-alive"));
                } catch (IOException | IllegalStateException exception) {
                    emitter.complete();
                    removeEmitter(eventId, emitter);
                }
            }
        });
    }

    private void removeEmitter(Long eventId, SseEmitter emitter) {
        emittersByEvent.computeIfPresent(eventId, (id, current) -> {
            current.remove(emitter);
            return current.isEmpty() ? null : current;
        });
    }
}
