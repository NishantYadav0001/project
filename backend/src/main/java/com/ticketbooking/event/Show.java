package com.ticketbooking.event;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;

@Entity
@Table(
        name = "shows",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_shows_event_screen_start",
                columnNames = {"event_id", "screen_name", "start_time"}
        ),
        indexes = @Index(name = "idx_shows_event", columnList = "event_id")
)
public class Show {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "start_time", nullable = false)
    private Instant startTime;

    @Column(name = "screen_name", nullable = false, length = 100)
    private String screenName;

    protected Show() {
    }

    public Show(Event event, Instant startTime, String screenName) {
        this.event = event;
        this.startTime = startTime;
        this.screenName = screenName;
    }

    public Long getId() {
        return id;
    }

    public Event getEvent() {
        return event;
    }

    public Instant getStartTime() {
        return startTime;
    }

    public String getScreenName() {
        return screenName;
    }
}
