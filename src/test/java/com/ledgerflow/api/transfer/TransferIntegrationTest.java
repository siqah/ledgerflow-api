package com.ledgerflow.api.transfer;

import com.ledgerflow.api.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransferIntegrationTest extends AbstractIntegrationTest {

    @Test
    void transfer_happyPath_replayAndLookupAreScopedToParticipants() throws Exception {
        String alice = registerToken("alice@example.com");
        String bob = registerToken("bob@example.com");
        String cara = registerToken("cara@example.com");
        UUID bobWalletId = walletId(bob);

        MvcResult created = mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "transfer-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "150.00", "Lunch")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amount").value(150.00))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(header().exists("X-Request-Id"))
                .andReturn();
        String transferId = read(created).get("transferId").asText();

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "transfer-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "150.00", "Lunch")))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.transferId").value(transferId));

        assertBalance(alice, "850.0000");
        assertBalance(bob, "1150.0000");

        mockMvc.perform(get("/api/transfers/" + transferId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transferId").value(transferId))
                .andExpect(jsonPath("$.description").value("Lunch"));

        mockMvc.perform(get("/api/transfers/" + transferId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + bob))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/transfers/" + transferId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + cara))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/wallets/reconcile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BALANCED"));
    }

    @Test
    void transfer_failureCases_returnProblemDetails() throws Exception {
        String alice = registerToken("alice@example.com");
        String bob = registerToken("bob@example.com");
        UUID aliceWalletId = walletId(alice);
        UUID bobWalletId = walletId(bob);

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "10.00", "Missing key")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("Idempotency-Key")));

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "same-wallet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(aliceWalletId, "10.00", "To myself")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("different")));

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "missing-wallet")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(UUID.randomUUID(), "10.00", "Nobody")))
                .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "too-much")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "5000.00", "Too much")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Insufficient funds")));

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "zero")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "0", "Zero")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "negative")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "-5.00", "Negative")))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "conflict-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "10.00", "First")))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "conflict-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "11.00", "Different")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("different request payload")));

        assertBalance(alice, "990.0000");
    }

    @Test
    void transfer_currencyMismatch_returnsProblemDetailAndDoesNotMoveMoney() throws Exception {
        String alice = registerToken("alice@example.com");
        String bob = registerToken("bob@example.com");
        UUID bobWalletId = walletId(bob);
        jdbcTemplate.update("UPDATE wallets SET currency = 'EUR' WHERE id = ?", bobWalletId);

        mockMvc.perform(post("/api/transfers")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + alice)
                        .header("Idempotency-Key", "currency-mismatch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferBody(bobWalletId, "25.00", "Cross currency")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Bad request"))
                .andExpect(jsonPath("$.detail", containsString("Currency mismatch")))
                .andExpect(jsonPath("$.detail", containsString("USD")))
                .andExpect(jsonPath("$.detail", containsString("EUR")));

        assertBalance(alice, "1000.0000");
        assertBalance(bob, "1000.0000");
    }

    private void assertBalance(String token, String expected) throws Exception {
        var result = mockMvc.perform(get("/api/wallets/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        assertEquals(0, new BigDecimal(expected).compareTo(new BigDecimal(read(result).get("balance").asText())));
    }
}
