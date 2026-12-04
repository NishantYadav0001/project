package com.ticketbooking.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EventCatalogServiceTest {

    private static final String CACHE_KEY = "ticket-booking:event-catalog:v1";
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    @Test
    void returnsCachedEventCatalogWithoutQueryingRepositories() throws Exception {
        EventRepository eventRepository = mock(EventRepository.class);
        ShowRepository showRepository = mock(ShowRepository.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        RBucket<String> cache = mockStringBucket();
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        List<EventCatalogView> expected = List.of(new EventCatalogView(
                1L,
                "Concert",
                "Main Hall",
                Instant.parse("2026-01-01T10:00:00Z"),
                List.of(new EventShowView(
                        2L,
                        Instant.parse("2026-02-01T18:00:00Z"),
                        "Screen 1"
                ))
        ));
        when(redissonClient.<String>getBucket(CACHE_KEY, StringCodec.INSTANCE)).thenReturn(cache);
        when(cache.get()).thenReturn(objectMapper.writeValueAsString(expected));

        EventCatalogService service = new EventCatalogService(
                eventRepository,
                showRepository,
                redissonClient,
                objectMapper,
                CACHE_TTL
        );

        assertEquals(expected, service.getEvents());
        verify(eventRepository, never()).findAllByOrderByIdAsc();
    }

    @Test
    void cachesCatalogLoadedFromRepositoriesWithConfiguredTtl() {
        EventRepository eventRepository = mock(EventRepository.class);
        ShowRepository showRepository = mock(ShowRepository.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        RBucket<String> cache = mockStringBucket();
        Event event = mock(Event.class);
        Show show = mock(Show.class);
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        Instant eventCreatedAt = Instant.parse("2026-01-01T10:00:00Z");
        Instant startTime = Instant.parse("2026-02-01T18:00:00Z");

        when(redissonClient.<String>getBucket(CACHE_KEY, StringCodec.INSTANCE)).thenReturn(cache);
        when(cache.get()).thenReturn(null);
        when(eventRepository.findAllByOrderByIdAsc()).thenReturn(List.of(event));
        when(event.getId()).thenReturn(1L);
        when(event.getName()).thenReturn("Concert");
        when(event.getVenue()).thenReturn("Main Hall");
        when(event.getCreatedAt()).thenReturn(eventCreatedAt);
        when(showRepository.findAllByEventIdOrderByStartTimeAscIdAsc(1L))
                .thenReturn(List.of(show));
        when(show.getId()).thenReturn(2L);
        when(show.getStartTime()).thenReturn(startTime);
        when(show.getScreenName()).thenReturn("Screen 1");

        EventCatalogService service = new EventCatalogService(
                eventRepository,
                showRepository,
                redissonClient,
                objectMapper,
                CACHE_TTL
        );

        List<EventCatalogView> result = service.getEvents();

        assertEquals(1, result.size());
        assertEquals("Concert", result.get(0).name());
        verify(cache).set(anyString(), eq(CACHE_TTL));
    }

    @SuppressWarnings("unchecked")
    private RBucket<String> mockStringBucket() {
        return mock(RBucket.class);
    }
}
