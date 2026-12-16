package com.example.claims;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
class ClaimRepository {
    private final JdbcTemplate jdbc;

    ClaimRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // SQLite CURRENT_TIMESTAMP is UTC, without a zone suffix.
    private static Instant utc(String value) {
        return value == null ? null : Instant.parse(value.replace(' ', 'T') + "Z");
    }

    private static final RowMapper<Claim> MAP = (row, index) -> new Claim(
            UUID.fromString(row.getString("id")),
            new Claim.Submission(row.getString("policy_id"), row.getLong("amount_paise")),
            utc(row.getString("submitted_at")), row.getString("status"),
            row.getString("reason"), utc(row.getString("decided_at")));

    Claim submit(UUID key, UUID candidateId, Claim.Submission input) {
        jdbc.update("""
                INSERT INTO claims (id, request_key, policy_id, amount_paise)
                VALUES (?, ?, ?, ?) ON CONFLICT(request_key) DO NOTHING
                """, candidateId.toString(), key.toString(), input.policyId(), input.amountPaise());
        return jdbc.queryForObject("SELECT * FROM claims WHERE request_key = ?", MAP, key.toString());
    }

    Optional<Claim> find(UUID id) {
        return jdbc.query("SELECT * FROM claims WHERE id = ?", MAP, id.toString())
                .stream().findFirst();
    }

    void decide(UUID id, Claim.Decision decision) {
        // Both reviewers may see PENDING. Only the first write can change it.
        jdbc.update("""
                UPDATE claims SET status = ?, reason = ?, decided_at = CURRENT_TIMESTAMP
                WHERE id = ? AND status = 'PENDING'
                """, decision.outcome().name(), decision.reason(), id.toString());
    }
}
