package com.example.claims;

import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
class ClaimRepository {
    private final JdbcTemplate jdbc;

    ClaimRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Claim> MAP = (row, index) -> new Claim(
            row.getObject("id", UUID.class),
            new Claim.Submission(row.getString("policy_id"), row.getLong("amount_paise")),
            row.getTimestamp("submitted_at").toInstant(), row.getString("status"),
            row.getString("reason"), Optional.ofNullable(row.getTimestamp("decided_at"))
                    .map(Timestamp::toInstant).orElse(null));

    @Transactional
    public Claim submit(UUID key, UUID candidateId, Claim.Submission input, String actor) {
        int inserted = jdbc.update("""
                INSERT INTO claims (id, owner_id, request_key, policy_id, amount_paise)
                VALUES (?, ?, ?, ?, ?) ON CONFLICT(owner_id, request_key) DO NOTHING
                """, candidateId, actor, key, input.policyId(), input.amountPaise());
        if (inserted == 1) recordEvent(candidateId, "SUBMITTED", actor);
        return jdbc.queryForObject("SELECT * FROM claims WHERE owner_id = ? AND request_key = ?",
                MAP, actor, key);
    }

    Optional<Claim> find(UUID id, String actor, boolean staff) {
        return jdbc.query("SELECT * FROM claims WHERE id = ? AND (owner_id = ? OR ?)",
                MAP, id, actor, staff).stream().findFirst();
    }

    @Transactional
    public void decide(UUID id, Claim.Decision decision, String actor) {
        int changed = jdbc.update("""
                UPDATE claims SET status = ?, reason = ?, decided_at = clock_timestamp()
                WHERE id = ? AND status = 'PENDING'
                """, decision.outcome().name(), decision.reason(), id);
        if (changed == 1) recordEvent(id, decision.outcome().name(), actor);
    }

    private void recordEvent(UUID id, String action, String actor) {
        jdbc.update("INSERT INTO claim_events(claim_id, action, actor) VALUES (?, ?, ?)",
                id, action, actor);
    }
}
