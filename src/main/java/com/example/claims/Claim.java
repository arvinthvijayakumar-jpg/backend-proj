package com.example.claims;

import java.time.Instant;
import java.util.UUID;
import jakarta.validation.constraints.*;

public record Claim(UUID id, Submission submission, Instant submittedAt,
                    String status, String reason, Instant decidedAt) {
    public record Submission(@NotBlank @Size(max = 80) String policyId,
                             @Positive long amountPaise) {}

    public enum Outcome { APPROVED, REJECTED }

    public record Decision(@NotNull Outcome outcome,
                           @NotBlank @Size(max = 500) String reason) {}
}
