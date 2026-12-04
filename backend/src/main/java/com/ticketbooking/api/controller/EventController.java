package com.ticketbooking.api.controller;

import com.ticketbooking.event.EventCatalogService;
import com.ticketbooking.event.EventCatalogView;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventCatalogService eventCatalogService;

    public EventController(EventCatalogService eventCatalogService) {
        this.eventCatalogService = eventCatalogService;
    }

    @GetMapping
    public List<EventCatalogView> getEvents() {
        return eventCatalogService.getEvents();
    }
}
