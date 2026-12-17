package com.finledger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndBankingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void loginModeIsDisabledWhenDemoLoginIsOff() throws Exception {
        mockMvc.perform(get("/api/auth/mode"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.demoLoginEnabled").value(false));
    }

    @Test
    void depositTransferIdempotencyAndHistoryWork() throws Exception {
        String aliceToken = register("alice");
        String bobToken = register("bob");
        String aliceAccount = createAccount(aliceToken);
        String bobAccount = createAccount(bobToken);

        // Deposit is idempotent for the same Idempotency-Key.
        MvcResult firstDeposit = deposit(aliceToken, aliceAccount, "1000.00", "deposit-alice-1")
                .andExpect(status().isCreated())
                .andReturn();
        String depositReference = referenceOf(firstDeposit);

        deposit(aliceToken, aliceAccount, "1000.00", "deposit-alice-1")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referenceNo").value(depositReference));

        assertThat(balanceOf(aliceToken, aliceAccount)).isEqualByComparingTo("1000.0000");

        // A transfer moves money atomically and is idempotent.
        MvcResult firstTransfer = mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + aliceToken)
                        .header("Idempotency-Key", "transfer-alice-bob-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fromAccountNumber", aliceAccount,
                                "toAccountNumber", bobAccount,
                                "amount", new BigDecimal("300.00"),
                                "description", "Rent share"
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        String transferReference = referenceOf(firstTransfer);

        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + aliceToken)
                        .header("Idempotency-Key", "transfer-alice-bob-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fromAccountNumber", aliceAccount,
                                "toAccountNumber", bobAccount,
                                "amount", new BigDecimal("300.00"),
                                "description", "Rent share"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.referenceNo").value(transferReference));

        assertThat(balanceOf(aliceToken, aliceAccount)).isEqualByComparingTo("700.0000");
        assertThat(balanceOf(bobToken, bobAccount)).isEqualByComparingTo("300.0000");

        // Transaction history is visible to both account owners.
        mockMvc.perform(get("/api/accounts/{accountNumber}/transactions", aliceAccount)
                        .header("Authorization", "Bearer " + aliceToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].type").value("TRANSFER"))
                .andExpect(jsonPath("$.content[1].type").value("DEPOSIT"));

        mockMvc.perform(get("/api/accounts/{accountNumber}/transactions", bobAccount)
                        .header("Authorization", "Bearer " + bobToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1));

        // Insufficient funds are rejected without changing balances.
        mockMvc.perform(post("/api/transfers")
                        .header("Authorization", "Bearer " + aliceToken)
                        .header("Idempotency-Key", "transfer-too-large")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "fromAccountNumber", aliceAccount,
                                "toAccountNumber", bobAccount,
                                "amount", new BigDecimal("5000.00")
                        ))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_FUNDS"));

        // A customer cannot operate another customer's account.
        deposit(bobToken, aliceAccount, "1.00", "cross-user-deposit")
                .andExpect(status().isForbidden());

        assertThat(balanceOf(aliceToken, aliceAccount)).isEqualByComparingTo("700.0000");
    }

    @Test
    void unauthenticatedRequestsAreRejected() throws Exception {
        mockMvc.perform(get("/api/accounts"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void loginReturnsTokenAndRejectsWrongPassword() throws Exception {
        String email = "login-" + UUID.randomUUID() + "@finledger.test";
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Password123!",
                                "fullName", "Login Test"
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Password123!"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "WrongPassword!"
                        ))))
                .andExpect(status().isUnauthorized());
    }

    private String register(String prefix) throws Exception {
        String email = prefix + "-" + UUID.randomUUID() + "@finledger.test";
        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email,
                                "password", "Password123!",
                                "fullName", prefix
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }

    private String createAccount(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/accounts")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("currency", "CNY"))))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("accountNumber")
                .asText();
    }

    private org.springframework.test.web.servlet.ResultActions deposit(
            String token,
            String accountNumber,
            String amount,
            String idempotencyKey
    ) throws Exception {
        return mockMvc.perform(post("/api/accounts/{accountNumber}/deposit", accountNumber)
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", idempotencyKey)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of(
                        "amount", new BigDecimal(amount)
                ))));
    }

    private BigDecimal balanceOf(String token, String accountNumber) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/accounts/{accountNumber}", accountNumber)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.get("balance").decimalValue();
    }

    private String referenceOf(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("referenceNo")
                .asText();
    }
}
