package com.example.claims;

import java.util.concurrent.TimeUnit;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
@ConditionalOnProperty(name = "claims.events.enabled", matchIfMissing = true)
class EventRelay {
    private static final String TOPIC = "claims.lifecycle.v1";
    record Event(long eventId, String claimId, String action) {}
    private final JdbcTemplate jdbc;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper json;

    EventRelay(JdbcTemplate jdbc, KafkaTemplate<String, String> kafka, ObjectMapper json) {
        this.jdbc = jdbc;
        this.kafka = kafka;
        this.json = json;
    }

    @Bean
    NewTopic lifecycleTopic() {
        return TopicBuilder.name(TOPIC).partitions(3).replicas(1).build();
    }

    @Scheduled(fixedDelay = 1000)
    public void publish() throws Exception {
        var batch = jdbc.query("""
                SELECT seq, claim_id, action FROM claim_events
                WHERE published_at IS NULL ORDER BY seq LIMIT 100
                """, (rs, i) -> new Event(rs.getLong(1), rs.getString(2), rs.getString(3)));
        for (Event event : batch) {
            kafka.send(TOPIC, event.claimId(), json.writeValueAsString(event)).get(25, TimeUnit.SECONDS);
            jdbc.update("UPDATE claim_events SET published_at = clock_timestamp() WHERE seq = ? AND published_at IS NULL",
                    event.eventId());
        }
    }

    // A crash after Kafka acknowledges a send can replay the same event ID.
    @KafkaListener(topics = TOPIC, groupId = "claims-report-v1")
    public void process(String payload) throws Exception {
        Event event = json.readValue(payload, Event.class);
        jdbc.update("INSERT INTO processed_events(event_id, action) VALUES (?, ?) ON CONFLICT DO NOTHING",
                event.eventId(), event.action());
    }
}
