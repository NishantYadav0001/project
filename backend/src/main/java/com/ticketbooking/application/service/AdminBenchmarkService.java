package com.ticketbooking.application.service;

import com.ticketbooking.api.dto.BenchmarkStats;

public interface AdminBenchmarkService {

    BenchmarkStats resetBenchmarkData();

    BenchmarkStats getStats();
}
