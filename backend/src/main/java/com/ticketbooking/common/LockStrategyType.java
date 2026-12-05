package com.ticketbooking.common;

public enum LockStrategyType {
    NAIVE,
    JVM_LOCAL,
    OPTIMISTIC,
    PESSIMISTIC,
    CONSTRAINT,
    REDIS,
    REDIS_NO_BACKSTOP,
    QUEUE_SERIALIZED
}
