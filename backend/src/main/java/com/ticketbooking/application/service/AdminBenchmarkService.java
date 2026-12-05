package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.BenchmarkStats;

public interface AdminBenchmarkService {

    BenchmarkStats resetBenchmarkData();

    BenchmarkStats resetBenchmarkData(int seats, long seed);

    BenchmarkStats getStats();

    boolean setUniqueIndexEnabled(boolean enabled);
}
