package com.ticketbooking.event;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;

@Service
public class EventCatalogService {

    private static final String CACHE_KEY = "ticket-booking:event-catalog:v1";
    private static final TypeReference<List<EventCatalogView>> EVENT_LIST_TYPE =
            new TypeReference<>() {
            };

    private final EventRepository eventRepository;
    private final ShowRepository showRepository;
    private final RedissonClient redissonClient;
    private final ObjectMapper objectMapper;
    private final Duration cacheTtl;

    public EventCatalogService(
            EventRepository eventRepository,
            ShowRepository showRepository,
            RedissonClient redissonClient,
            ObjectMapper objectMapper,
            @Value("${app.event-cache.ttl:PT5M}") Duration cacheTtl
    ) {
        this.eventRepository = eventRepository;
        this.showRepository = showRepository;
        this.redissonClient = redissonClient;
        this.objectMapper = objectMapper;
        if (cacheTtl.isNegative() || cacheTtl.isZero()) {
            throw new IllegalArgumentException("Event catalog cache TTL must be positive.");
        }
        this.cacheTtl = cacheTtl;
    }

    @Transactional(readOnly = true)
    public List<EventCatalogView> getEvents() {
        RBucket<String> cache = redissonClient.getBucket(CACHE_KEY, StringCodec.INSTANCE);
        String cachedJson = cache.get();
        if (cachedJson != null) {
            return deserialize(cachedJson);
        }

        List<EventCatalogView> events = eventRepository.findAllByOrderByIdAsc().stream()
                .map(event -> new EventCatalogView(
                        event.getId(),
                        event.getName(),
                        event.getVenue(),
                        event.getCreatedAt(),
                        showRepository.findAllByEventIdOrderByStartTimeAscIdAsc(event.getId())
                                .stream()
                                .map(show -> new EventShowView(
                                        show.getId(),
                                        show.getStartTime(),
                                        show.getScreenName()
                                ))
                                .toList()
                ))
                .toList();
        try {
            cache.set(objectMapper.writeValueAsString(events), cacheTtl);
            return events;
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Event catalog could not be cached.", exception);
        }
    }

    private List<EventCatalogView> deserialize(String cachedJson) {
        try {
            return objectMapper.readValue(cachedJson, EVENT_LIST_TYPE);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cached event catalog could not be decoded.", exception);
        }
    }
}
