package com.ledgerflow.api.security;

import com.ledgerflow.api.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@TestPropertySource(properties = {
        "app.rate-limit.auth.capacity=3",
        "app.rate-limit.auth.refill-per-second=0",
        "app.rate-limit.transfers.capacity=2",
        "app.rate-limit.transfers.refill-per-second=0"
})
class RateLimitIntegrationTest extends AbstractIntegrationTest {

    @Test
    void authEndpoints_areRateLimited() throws Exception {
        String body = registerBody("nobody@example.com", "Password123!");
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.title").value("Too many requests"))
                .andExpect(header().exists("X-Request-Id"));
    }

    @Test
    void transferEndpoints_areRateLimited() throws Exception {
        String alice = registerToken("alice-limit@example.com");
        String bob = registerToken("bob-limit@example.com");
        UUID bobWalletId = walletId(bob);

        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/transfers")
                            .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                            .header("Idempotency-Key", "limit-" + i)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(transferBody(bobWalletId, "10.00", "limited " + i)))
                    .andExpect(status().isCreated());
        }

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "limit-blocked")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "10.00", "blocked")))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.title").value("Too many requests"));

        var balance = mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/wallets/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice))
                .andExpect(status().isOk())
                .andReturn();
        org.junit.jupiter.api.Assertions.assertEquals(
                0,
                new java.math.BigDecimal("980.0000").compareTo(new java.math.BigDecimal(read(balance).get("balance").asText())));
    }
}
