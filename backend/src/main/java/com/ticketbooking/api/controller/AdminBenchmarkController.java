package com.ticketbooking.api.controller;

import com.ticketbooking.api.dto.BenchmarkStats;
import com.ticketbooking.application.service.AdminBenchmarkService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminBenchmarkController {

    private final AdminBenchmarkService adminBenchmarkService;

    public AdminBenchmarkController(AdminBenchmarkService adminBenchmarkService) {
        this.adminBenchmarkService = adminBenchmarkService;
    }

    @PostMapping("/reset")
    public BenchmarkStats reset(
            @RequestParam(required = false) Integer seats,
            @RequestParam(required = false) Long seed
    ) {
        if (seats == null && seed == null) {
            return adminBenchmarkService.resetBenchmarkData();
        }
        return adminBenchmarkService.resetBenchmarkData(
                seats == null ? 50 : seats,
                seed == null ? 0L : seed
        );
    }

    @PostMapping("/experiment/index")
    public Map<String, Boolean> setUniqueIndex(@RequestParam boolean enabled) {
        if (!adminBenchmarkService.setUniqueIndexEnabled(enabled)) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Experiment mode is disabled. Set EXPERIMENT_MODE=true to change index policy."
            );
        }
        return Map.of("uniqueIndexEnabled", enabled);
    }

    @GetMapping("/stats")
    public BenchmarkStats stats() {
        return adminBenchmarkService.getStats();
    }
}
