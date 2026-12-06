package com.csen503.chat.metrics;

import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * HTTP endpoint for the metrics: GET http://<laptop-ip>:8080/api/metrics  -> JSON.
 * dashboard.html calls this every second.
 */
@RestController
public class MetricsController {

    private final MetricsService metricsService;

    public MetricsController(MetricsService metricsService) {
        this.metricsService = metricsService;
    }

    @GetMapping("/api/metrics")
    public Map<String, Object> metrics() {
        return metricsService.snapshot();
    }
}