package com.ticketbooking.config;

import com.ticketbooking.common.LockStrategyType;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.redisson.api.RStream;
import org.redisson.api.RedissonClient;
import org.redisson.api.stream.StreamAddArgs;
import org.redisson.client.codec.StringCodec;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.mockito.ArgumentMatchers;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookingTelemetryFilterTest {

    @Test
    void publishesBookingTelemetryToTheRedisStreamConsumedBySelector() throws Exception {
        RedissonClient redissonClient = mock(RedissonClient.class);
        DecisionStrategyProvider decisionStrategyProvider = mock(DecisionStrategyProvider.class);
        RStream<String, String> stream = mockStringStream();
        when(decisionStrategyProvider.selectedStrategy(LockStrategyType.REDIS))
                .thenReturn(LockStrategyType.CONSTRAINT);
        when(redissonClient.<String, String>getStream(
                eq("telemetry:requests"),
                eq(StringCodec.INSTANCE)
        )).thenReturn(stream);

        BookingTelemetryFilter filter = new BookingTelemetryFilter(
                redissonClient,
                decisionStrategyProvider,
                LockStrategyType.REDIS
        );
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI("/api/bookings/reserve");
        request.setServerName("localhost");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(
                request,
                response,
                (servletRequest, servletResponse) ->
                        ((HttpServletResponse) servletResponse).setStatus(201)
        );

        verify(redissonClient).getStream("telemetry:requests", StringCodec.INSTANCE);
        verify(stream).add(ArgumentMatchers.<StreamAddArgs<String, String>>any());
    }

    @SuppressWarnings("unchecked")
    private static RStream<String, String> mockStringStream() {
        return mock(RStream.class);
    }
}
