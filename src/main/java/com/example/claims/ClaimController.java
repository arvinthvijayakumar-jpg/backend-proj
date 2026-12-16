package com.example.claims;

import io.swagger.v3.oas.annotations.Operation;

import java.net.URI;
import org.springframework.security.core.Authentication;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping("/claims")
class ClaimController {
    private final ClaimRepository claims;

    ClaimController(ClaimRepository claims) {
        this.claims = claims;
    }

    @Operation(summary = "Submit a claim with a UUID retry key (submitter)")
    @PostMapping
    ResponseEntity<Claim> submit(@RequestHeader("Idempotency-Key") UUID key,
                                 @Valid @RequestBody Claim.Submission submission, Authentication user) {
        UUID candidate = UUID.randomUUID();
        Claim claim = claims.submit(key, candidate, submission, user.getName());
        if (!claim.submission().equals(submission)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Key already used for another claim");
        }
        return candidate.equals(claim.id())
                ? ResponseEntity.created(URI.create("/claims/" + candidate)).body(claim)
                : ResponseEntity.ok(claim);
    }

    @Operation(summary = "Read a claim (owner or staff)")
    @GetMapping("/{id}")
    Claim find(@PathVariable UUID id, Authentication user) {
        boolean staff = user.getAuthorities().stream().anyMatch(a ->
                a.getAuthority().equals("SCOPE_review") || a.getAuthority().equals("SCOPE_audit"));
        return claims.find(id, user.getName(), staff).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Claim not found"));
    }

    @Operation(summary = "Record a final decision (reviewer)")
    @PutMapping("/{id}/decision")
    Claim decide(@PathVariable UUID id, @Valid @RequestBody Claim.Decision decision, Authentication user) {
        claims.decide(id, decision, user.getName());
        Claim current = find(id, user);
        if (!decision.outcome().name().equals(current.status())
                || !decision.reason().equals(current.reason())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Claim already decided");
        }
        return current;
    }
}
