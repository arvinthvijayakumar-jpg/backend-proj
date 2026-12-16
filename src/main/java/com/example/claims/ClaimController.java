package com.example.claims;

import java.net.URI;
import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/claims")
class ClaimController {
    private final ClaimRepository claims;

    ClaimController(ClaimRepository claims) {
        this.claims = claims;
    }

    @PostMapping
    ResponseEntity<Claim> submit(@RequestHeader("Idempotency-Key") UUID key,
                                 @Valid @RequestBody Claim.Submission submission) {
        UUID candidate = UUID.randomUUID();
        Claim claim = claims.submit(key, candidate, submission);
        if (!claim.submission().equals(submission)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Key already used for another claim");
        }
        return candidate.equals(claim.id())
                ? ResponseEntity.created(URI.create("/claims/" + candidate)).body(claim)
                : ResponseEntity.ok(claim);
    }

    @GetMapping("/{id}")
    Claim find(@PathVariable UUID id) {
        return claims.find(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Claim not found"));
    }

    @PutMapping("/{id}/decision")
    Claim decide(@PathVariable UUID id, @Valid @RequestBody Claim.Decision decision) {
        claims.decide(id, decision);
        Claim current = find(id);
        if (!decision.outcome().name().equals(current.status())
                || !decision.reason().equals(current.reason())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Claim already decided");
        }
        return current;
    }
}
