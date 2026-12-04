package com.ticketbooking.inventory;

import com.ticketbooking.common.LockStrategyType;
import com.ticketbooking.domain.exception.InvalidStrategyException;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class SeatLockStrategyFactory {

    private final Map<LockStrategyType, SeatLockStrategy> strategies;

    public SeatLockStrategyFactory(List<SeatLockStrategy> implementations) {
        Map<LockStrategyType, SeatLockStrategy> discovered =
                new EnumMap<>(LockStrategyType.class);
        for (SeatLockStrategy strategy : implementations) {
            if (discovered.put(strategy.getStrategyType(), strategy) != null) {
                throw new IllegalStateException(
                        "Duplicate seat lock strategy: " + strategy.getStrategyType()
                );
            }
        }
        this.strategies = Map.copyOf(discovered);
    }

    public SeatLockStrategy getStrategy(LockStrategyType type) {
        SeatLockStrategy strategy = strategies.get(type);
        if (strategy == null) {
            throw new InvalidStrategyException("No seat lock strategy is registered for " + type + ".");
        }
        return strategy;
    }
}
