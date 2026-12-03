package com.ticketbooking.application.strategy;

import com.ticketbooking.domain.exception.InvalidStrategyException;
import com.ticketbooking.domain.model.LockStrategyType;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Component
public class BookingStrategyFactory {

    private final Map<LockStrategyType, BookingLockStrategy> strategies;

    public BookingStrategyFactory(List<BookingLockStrategy> strategyImplementations) {
        Map<LockStrategyType, BookingLockStrategy> discoveredStrategies =
                new EnumMap<>(LockStrategyType.class);
        for (BookingLockStrategy strategy : strategyImplementations) {
            BookingLockStrategy previous = discoveredStrategies.put(
                    strategy.getStrategyType(), strategy
            );
            if (previous != null) {
                throw new IllegalStateException(
                        "Multiple booking lock strategies registered for " + strategy.getStrategyType()
                );
            }
        }
        this.strategies = Map.copyOf(discoveredStrategies);
    }

    public BookingLockStrategy getStrategy(LockStrategyType strategyType) {
        BookingLockStrategy strategy = strategies.get(strategyType);
        if (strategy == null) {
            throw new InvalidStrategyException("No booking strategy is registered for " + strategyType + ".");
        }
        return strategy;
    }
}
