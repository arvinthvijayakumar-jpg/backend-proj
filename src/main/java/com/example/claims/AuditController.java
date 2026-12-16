package com.example.claims;

import io.swagger.v3.oas.annotations.Operation;

import java.util.*;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@SecurityRequirement(name = "bearer")
class AuditController {
    private final JdbcTemplate jdbc;

    AuditController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Operation(summary = "Read the ordered audit history (auditor)")
    @GetMapping("/claims/{id}/history")
    List<Map<String, Object>> history(@PathVariable UUID id) {
        var events = jdbc.queryForList("""
                SELECT seq, action, actor, occurred_at, published_at
                FROM claim_events WHERE claim_id = ? ORDER BY seq
                """, id);
        if (events.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return events;
    }

    @Operation(summary = "Compare claim totals and Kafka processing counts (auditor)")
    @GetMapping("/reports/summary")
    Map<String, Object> summary() {
        return Map.of("claims", jdbc.queryForList("""
                SELECT status, count(*) AS claims, sum(amount_paise) AS total_paise
                FROM claims GROUP BY status ORDER BY status
                """), "processed", jdbc.queryForList("""
                SELECT action, count(*) AS events FROM processed_events GROUP BY action ORDER BY action
                """), "unpublished", jdbc.queryForObject(
                "SELECT count(*) FROM claim_events WHERE published_at IS NULL", Long.class));
    }
}
