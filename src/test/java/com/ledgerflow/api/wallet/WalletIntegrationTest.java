package com.ledgerflow.api.wallet;

import com.ledgerflow.api.support.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import java.math.BigDecimal;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WalletIntegrationTest extends AbstractIntegrationTest {

    @Test
    void walletAndReconciliation_freshWalletIsBalanced() throws Exception {
        String token = registerToken("ada@example.com");

        mockMvc.perform(get("/api/wallets/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("ada@example.com"))
                .andExpect(jsonPath("$.currency").value("USD"));

        var result = mockMvc.perform(get("/api/wallets/reconcile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("BALANCED"))
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.ledgerEntryCount").value(1))
                .andReturn();

        var json = read(result);
        assertEquals(0, new BigDecimal(json.get("storedBalance").asText())
                .compareTo(new BigDecimal(json.get("computedBalance").asText())));
        assertEquals(0, new BigDecimal(json.get("drift").asText()).compareTo(BigDecimal.ZERO));
        assertEquals(0, new BigDecimal("1000").compareTo(new BigDecimal(json.get("storedBalance").asText())));
    }

    @Test
    void reconcile_reportsDriftWhenStoredBalanceIsTampered() throws Exception {
        String token = registerToken("ada@example.com");
        UUID walletId = walletId(token);
        jdbcTemplate.update("UPDATE wallets SET balance = balance + 5 WHERE id = ?", walletId);

        var result = mockMvc.perform(get("/api/wallets/reconcile")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRIFT_DETECTED"))
                .andReturn();

        assertEquals(0, new BigDecimal("5").compareTo(new BigDecimal(read(result).get("drift").asText())));
    }

    @Test
    void transactions_rejectPageSizeAboveTheGuardrail() throws Exception {
        String token = registerToken("ada@example.com");

        mockMvc.perform(get("/api/wallets/transactions")
                        .param("size", "101")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("100")));

        mockMvc.perform(get("/api/wallets/transactions")
                        .param("size", "0")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/wallets/transactions")
                        .param("size", "20")
                        .param("type", "CREDIT")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].type").value("CREDIT"))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.page.number").value(0));
    }
}
