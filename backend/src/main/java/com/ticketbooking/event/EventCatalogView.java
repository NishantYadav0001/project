package com.ticketbooking.event;

import java.time.Instant;
import java.util.List;

public record EventCatalogView(
        Long id,
        String name,
        String venue,
        Instant createdAt,
        List<EventShowView> shows
) {
}
