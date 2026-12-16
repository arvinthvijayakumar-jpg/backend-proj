package com.example.claims;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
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
}
