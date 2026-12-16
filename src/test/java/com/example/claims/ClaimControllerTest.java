package com.example.claims;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:sqlite::memory:",
        "spring.datasource.hikari.maximum-pool-size=1"})
@AutoConfigureMockMvc
class ClaimControllerTest {
    @Autowired MockMvc mvc;
    private final UUID key = UUID.randomUUID();

    private ResultActions submit(String amount) throws Exception {
        return mvc.perform(post("/claims").header("Idempotency-Key", key.toString())
                .contentType("application/json")
                .content("""
                        {"policyId":"P1","amountPaise":%s}
                        """.formatted(amount)));
    }

    @Test
    void conflictingRetryLeavesOriginalClaimIntact() throws Exception {
        String original = submit("500").andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        submit("501").andExpect(status().isConflict());
        submit("500").andExpect(status().isOk()).andExpect(content().string(original));
    }

    @Test
    void invalidAmountsDoNotReserveKey() throws Exception {
        submit("0").andExpect(status().isBadRequest());
        submit("1.5").andExpect(status().isBadRequest());
        submit("1").andExpect(status().isCreated());
    }

    @Test
    void decisionIsFinalAndCanBeRetried() throws Exception {
        String path = submit("500").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn().getResponse().getHeader("Location");
        String decision = path + "/decision";
        mvc.perform(put(decision).contentType("application/json")
                .content("""
                        {"outcome":"REJECTED","reason":" "}
                        """)).andExpect(status().isBadRequest());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put(decision).contentType("application/json")
                    .content("""
                            {"outcome":"APPROVED","reason":"Coverage verified"}
                            """)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.decidedAt").isNotEmpty());
        }
        mvc.perform(put(decision).contentType("application/json")
                .content("""
                        {"outcome":"REJECTED","reason":"Duplicate"}
                        """)).andExpect(status().isConflict());
        mvc.perform(get(path)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reason").value("Coverage verified"));
        submit("500").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void unknownClaimReturnsNotFound() throws Exception {
        mvc.perform(get("/claims/{id}", UUID.randomUUID())).andExpect(status().isNotFound());
    }
}
