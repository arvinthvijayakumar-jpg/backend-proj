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

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

@SpringBootTest(properties = {"claims.events.enabled=false", "JWT_SECRET=0123456789abcdef0123456789abcdef",
        "SUBMIT_PASSWORD=test-s", "REVIEW_PASSWORD=test-r", "AUDIT_PASSWORD=test-a"})
@AutoConfigureMockMvc
class ClaimControllerTest {
    @Autowired MockMvc mvc;
    private final UUID key = UUID.randomUUID();

    private ResultActions submit(String amount) throws Exception {
        return mvc.perform(post("/claims").with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_submit"))).header("Idempotency-Key", key.toString())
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
        mvc.perform(put(decision).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_review"))).contentType("application/json")
                .content("""
                        {"outcome":"REJECTED","reason":" "}
                        """)).andExpect(status().isBadRequest());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(put(decision).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_review"))).contentType("application/json")
                    .content("""
                            {"outcome":"APPROVED","reason":"Coverage verified"}
                            """)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.decidedAt").isNotEmpty());
        }
        mvc.perform(put(decision).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_review"))).contentType("application/json")
                .content("""
                        {"outcome":"REJECTED","reason":"Duplicate"}
                        """)).andExpect(status().isConflict());
        mvc.perform(get(path).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_submit")))).andExpect(status().isOk())
                .andExpect(jsonPath("$.reason").value("Coverage verified"));
        submit("500").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("APPROVED"));
    }

    @Test
    void unknownClaimReturnsNotFound() throws Exception {
        mvc.perform(get("/claims/{id}", UUID.randomUUID()).with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_submit")))).andExpect(status().isNotFound());
    }

    @Test
    void enforcesOwnershipAndStaffPermissions() throws Exception {
        String path = submit("150").andReturn().getResponse().getHeader("Location");
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        var other = jwt().jwt(j -> j.subject("other")).authorities(new SimpleGrantedAuthority("SCOPE_submit"));
        mvc.perform(get(path).with(other)).andExpect(status().isNotFound());
        mvc.perform(get("/reports/summary").with(other)).andExpect(status().isForbidden());
        mvc.perform(put(path + "/decision").with(other)).andExpect(status().isForbidden());
        submit("150").andExpect(status().isOk());
        mvc.perform(get(path + "/history").with(jwt().authorities(new SimpleGrantedAuthority("SCOPE_audit"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }
}
