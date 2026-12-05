package com.ticketbooking.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class BookingArrivalOrderFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if ("POST".equalsIgnoreCase(request.getMethod())
                && "/api/bookings/reserve".equals(request.getRequestURI())) {
            response.setHeader("X-Server-Arrival-Nanos", Long.toString(System.nanoTime()));
            response.setHeader(
                    "X-Server-Instance",
                    System.getenv().getOrDefault("HOSTNAME", request.getServerName())
            );
        }
        filterChain.doFilter(request, response);
    }
}
