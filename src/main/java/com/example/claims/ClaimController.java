package com.example.claims;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/claims")
class ClaimController {
    record Submission(@NotBlank @Size(max = 80) String policyId, @Positive long amountPaise) {}
    record Claim(UUID id, Submission submission) {}

    private final ConcurrentHashMap<UUID, Claim> claims = new ConcurrentHashMap<>();

    @PostMapping
    ResponseEntity<Claim> submit(@RequestHeader("Idempotency-Key") UUID key,
                                 @Valid @RequestBody Submission submission) {
        Claim candidate = new Claim(UUID.randomUUID(), submission);
        Claim existing = claims.putIfAbsent(key, candidate);
        if (existing == null) {
            return ResponseEntity.status(HttpStatus.CREATED).body(candidate);
        }
        if (!existing.submission().equals(submission)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Key already used for another claim");
        }
        return ResponseEntity.ok(existing);
    }
}
