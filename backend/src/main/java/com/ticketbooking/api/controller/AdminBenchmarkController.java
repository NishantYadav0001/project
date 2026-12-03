package com.ticketbooking.api.controller;

import com.ticketbooking.api.dto.BenchmarkStats;
import com.ticketbooking.application.service.AdminBenchmarkService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
public class AdminBenchmarkController {

    private final AdminBenchmarkService adminBenchmarkService;

    public AdminBenchmarkController(AdminBenchmarkService adminBenchmarkService) {
        this.adminBenchmarkService = adminBenchmarkService;
    }

    @PostMapping("/reset")
    public BenchmarkStats reset() {
        return adminBenchmarkService.resetBenchmarkData();
    }

    @GetMapping("/stats")
    public BenchmarkStats stats() {
        return adminBenchmarkService.getStats();
    }
}
