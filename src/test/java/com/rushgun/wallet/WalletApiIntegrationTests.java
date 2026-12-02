package com.rushgun.wallet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class WalletApiIntegrationTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JdbcTemplate jdbc;

    private String aliceToken;
    private String bobToken;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.update("DELETE FROM wallet_transactions");
        jdbc.update("DELETE FROM wallets");
        jdbc.update("DELETE FROM users");

        aliceToken = registerAndGetToken(
                "Alice Smith",
                "alice@example.com",
                "Password123",
                "+91 9876543210",
                "1998-05-14"
        );
        bobToken = registerAndGetToken(
                "Bob Jones",
                "bob@example.com",
                "Password123",
                "9123456789",
                "1996-11-22"
        );
    }

    private String registerAndGetToken(
            String name,
            String email,
            String password,
            String mobileNumber,
            String birthDate) throws Exception {
        String body = mapper.writeValueAsString(Map.of(
                "name", name,
                "email", email,
                "password", password,
                "mobileNumber", mobileNumber,
                "birthDate", birthDate
        ));

        String response = mvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.birthDate").value(birthDate))
                .andReturn()
                .getResponse()
                .getContentAsString();

        return mapper.readTree(response).get("token").asText();
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        String body = mapper.writeValueAsString(Map.of(
                "email", email,
                "password", password
        ));

        String response = mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        return mapper.readTree(response).get("token").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void registerStoresProfileFieldsInDatabaseAndRejectsDuplicatesAndInvalidBirthDate() throws Exception {
        Map<String, Object> aliceRow = jdbc.queryForMap(
                "SELECT name, email, mobile_number, DATE_FORMAT(birth_date, '%Y-%m-%d') AS birth_date FROM users WHERE email = ?",
                "alice@example.com"
        );
        assertEquals("Alice Smith", aliceRow.get("name"));
        assertEquals("+919876543210", aliceRow.get("mobile_number"));
        assertEquals("1998-05-14", aliceRow.get("birth_date"));

        // Duplicate email -> 409
        mvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "name", "Alice Clone",
                                "email", "alice@example.com",
                                "password", "Password123",
                                "mobileNumber", "9998887776",
                                "birthDate", "1999-01-01"
                        ))))
                .andExpect(status().isConflict());

        // Duplicate mobile number -> 409
        mvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "name", "Another User",
                                "email", "another@example.com",
                                "password", "Password123",
                                "mobileNumber", "+919876543210",
                                "birthDate", "1999-01-01"
                        ))))
                .andExpect(status().isConflict());

        // Future birthDate -> 400
        mvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "name", "Future User",
                                "email", "future@example.com",
                                "password", "Password123",
                                "mobileNumber", "9988776655",
                                "birthDate", "2099-01-01"
                        ))))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/wallet")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice Smith"))
                .andExpect(jsonPath("$.mobileNumber").value("+919876543210"))
                .andExpect(jsonPath("$.balance").value(0.0))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void loginReturnsProfileAndInvalidPasswordFails() throws Exception {
        mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"password\":\"Password123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Alice Smith"))
                .andExpect(jsonPath("$.mobileNumber").value("+919876543210"))
                .andExpect(jsonPath("$.birthDate").value("1998-05-14"));

        mvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"alice@example.com\",\"password\":\"wrong-password\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void profileEndpointsReadUpdateAndChangePassword() throws Exception {
        mvc.perform(get("/user/me")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice Smith"))
                .andExpect(jsonPath("$.mobileNumber").value("+919876543210"))
                .andExpect(jsonPath("$.birthDate").value("1998-05-14"));

        // Updating to Bob's mobile number fails with 409
        mvc.perform(put("/user/me")
                        .header("Authorization", bearer(aliceToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "name", "Alice Updated",
                                "mobileNumber", "9123456789",
                                "birthDate", "1998-05-15"
                        ))))
                .andExpect(status().isConflict());

        // Valid profile update
        mvc.perform(put("/user/me")
                        .header("Authorization", bearer(aliceToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of(
                                "name", "Alice Updated",
                                "mobileNumber", "9876500000",
                                "birthDate", "1998-05-15"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice Updated"))
                .andExpect(jsonPath("$.mobileNumber").value("9876500000"))
                .andExpect(jsonPath("$.birthDate").value("1998-05-15"));

        // Change password with wrong current password fails
        mvc.perform(put("/user/password")
                        .header("Authorization", bearer(aliceToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"wrongPass\",\"newPassword\":\"NewPass1234\"}"))
                .andExpect(status().isBadRequest());

        // Change password succeeds and new password works
        mvc.perform(put("/user/password")
                        .header("Authorization", bearer(aliceToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password123\",\"newPassword\":\"NewPass1234\"}"))
                .andExpect(status().isOk());

        loginAndGetToken("alice@example.com", "NewPass1234");
    }

    @Test
    void walletEndpointsRequireAuthentication() throws Exception {
        mvc.perform(get("/wallet"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/user/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void addAndWithdrawAreIdempotentAndStoreNames() throws Exception {
        String addPayload = "{\"amount\":250.00,\"description\":\"Salary deposit\"}";

        mvc.perform(post("/wallet/add")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "alice-add-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(250.0))
                .andExpect(jsonPath("$.senderName").isEmpty())
                .andExpect(jsonPath("$.recipientName").value("Alice Smith"))
                .andExpect(jsonPath("$.toBalanceAfter").value(250.0))
                .andExpect(jsonPath("$.description").value("Salary deposit"))
                .andExpect(jsonPath("$.referenceId").isNotEmpty());

        // Idempotent replay
        mvc.perform(post("/wallet/add")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "alice-add-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(250.0));

        // Withdraw
        String withdrawPayload = "{\"amount\":75.00,\"description\":\"ATM cashout\"}";
        mvc.perform(post("/wallet/withdraw")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "alice-withdraw-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withdrawPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("WITHDRAW"))
                .andExpect(jsonPath("$.senderName").value("Alice Smith"))
                .andExpect(jsonPath("$.recipientName").isEmpty())
                .andExpect(jsonPath("$.fromBalanceAfter").value(175.0));

        // Idempotent withdraw replay
        mvc.perform(post("/wallet/withdraw")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "alice-withdraw-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(withdrawPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fromBalanceAfter").value(175.0));

        // Over-withdraw fails
        mvc.perform(post("/wallet/withdraw")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "alice-withdraw-2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":500.00}"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/wallet")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(175.0));
    }

    @Test
    void transferByEmailAndMobileStoresSenderAndRecipientNamesInDbAndResponse() throws Exception {
        mvc.perform(post("/wallet/add")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "fund-alice")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":500.00}"))
                .andExpect(status().isOk());

        // Transfer by email
        String txJson = mvc.perform(post("/wallet/transfer")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "alice-to-bob-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"bob@example.com\",\"amount\":125.00,\"description\":\"Dinner split\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.senderName").value("Alice Smith"))
                .andExpect(jsonPath("$.senderEmail").value("alice@example.com"))
                .andExpect(jsonPath("$.recipientName").value("Bob Jones"))
                .andExpect(jsonPath("$.recipientEmail").value("bob@example.com"))
                .andExpect(jsonPath("$.fromBalanceAfter").value(375.0))
                .andExpect(jsonPath("$.toBalanceAfter").value(125.0))
                .andExpect(jsonPath("$.description").value("Dinner split"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode txNode = mapper.readTree(txJson);
        long transferId = txNode.get("id").asLong();

        // Verify database row directly
        Map<String, Object> dbTx = jdbc.queryForMap(
                "SELECT sender_name, sender_email, recipient_name, recipient_email, description FROM wallet_transactions WHERE id = ?",
                transferId
        );
        assertEquals("Alice Smith", dbTx.get("sender_name"));
        assertEquals("alice@example.com", dbTx.get("sender_email"));
        assertEquals("Bob Jones", dbTx.get("recipient_name"));
        assertEquals("bob@example.com", dbTx.get("recipient_email"));
        assertEquals("Dinner split", dbTx.get("description"));

        // Transfer by mobile number
        mvc.perform(post("/wallet/transfer")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "alice-to-bob-mobile")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientMobileNumber\":\"9123456789\",\"amount\":25.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.senderName").value("Alice Smith"))
                .andExpect(jsonPath("$.recipientName").value("Bob Jones"))
                .andExpect(jsonPath("$.fromBalanceAfter").value(350.0))
                .andExpect(jsonPath("$.toBalanceAfter").value(150.0));

        // Single transaction lookup works for sender & recipient, denied for unrelated third user
        mvc.perform(get("/wallet/transactions/" + transferId)
                        .header("Authorization", bearer(bobToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.senderName").value("Alice Smith"))
                .andExpect(jsonPath("$.recipientName").value("Bob Jones"));

        String charlieToken = registerAndGetToken(
                "Charlie Brown",
                "charlie@example.com",
                "Password123",
                "9000011111",
                "1995-03-10"
        );
        mvc.perform(get("/wallet/transactions/" + transferId)
                        .header("Authorization", bearer(charlieToken)))
                .andExpect(status().isForbidden());

        // Wallet summary
        mvc.perform(get("/wallet/summary")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Alice Smith"))
                .andExpect(jsonPath("$.balance").value(350.0))
                .andExpect(jsonPath("$.totalCredited").value(500.0))
                .andExpect(jsonPath("$.totalDebited").value(150.0))
                .andExpect(jsonPath("$.transactionCount").value(3));
    }

    @Test
    void transactionHistorySupportsFiltering() throws Exception {
        mvc.perform(post("/wallet/add")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "hist-add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":300.00}"))
                .andExpect(status().isOk());

        mvc.perform(post("/wallet/transfer")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "hist-transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"bob@example.com\",\"amount\":50.00}"))
                .andExpect(status().isOk());

        mvc.perform(get("/wallet/transactions?direction=OUTGOING&type=TRANSFER")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].senderName").value("Alice Smith"))
                .andExpect(jsonPath("$.content[0].recipientName").value("Bob Jones"));

        mvc.perform(get("/wallet/transactions?direction=INCOMING")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("ADD"));

        mvc.perform(get("/wallet/transactions?direction=INVALID")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void insufficientBalanceDoesNotChangeEitherWallet() throws Exception {
        mvc.perform(post("/wallet/transfer")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "too-much")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"bob@example.com\",\"amount\":99.00}"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/wallet")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(jsonPath("$.balance").value(0.0));

        mvc.perform(get("/wallet")
                        .header("Authorization", bearer(bobToken)))
                .andExpect(jsonPath("$.balance").value(0.0));
    }

    @Test
    void sameUserCannotTransferToSelf() throws Exception {
        mvc.perform(post("/wallet/transfer")
                        .header("Authorization", bearer(aliceToken))
                        .header("Idempotency-Key", "self-transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"recipientEmail\":\"alice@example.com\",\"amount\":1.00}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminEndpointsManageUsersFreezeWalletsAndFilterTransactions() throws Exception {
        mvc.perform(get("/admin/wallets")
                        .header("Authorization", bearer(aliceToken)))
                .andExpect(status().isForbidden());

        jdbc.update("UPDATE users SET role='ADMIN' WHERE email='alice@example.com'");
        String adminToken = loginAndGetToken("alice@example.com", "Password123");

        mvc.perform(get("/admin/users")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].name").value("Alice Smith"));

        String walletsJson = mvc.perform(get("/admin/wallets")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode walletsContent = mapper.readTree(walletsJson).get("content");
        long bobWalletId = walletsContent.get(1).get("walletId").asLong();

        // Freeze Bob's wallet
        mvc.perform(patch("/admin/wallets/" + bobWalletId + "/freeze")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));

        // Bob cannot add money while frozen
        mvc.perform(post("/wallet/add")
                        .header("Authorization", bearer(bobToken))
                        .header("Idempotency-Key", "bob-frozen-add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.00}"))
                .andExpect(status().isForbidden());

        // Unfreeze Bob's wallet
        mvc.perform(patch("/admin/wallets/" + bobWalletId + "/unfreeze")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mvc.perform(post("/wallet/add")
                        .header("Authorization", bearer(bobToken))
                        .header("Idempotency-Key", "bob-unfrozen-add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":100.00}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recipientName").value("Bob Jones"));

        mvc.perform(get("/admin/transactions?type=ADD&email=bob@example.com")
                        .header("Authorization", bearer(adminToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].recipientName").value("Bob Jones"));

        // Verify null sender_name in DB for ADD transaction
        String dbSenderName = jdbc.queryForObject(
                "SELECT sender_name FROM wallet_transactions WHERE idempotency_key = ?",
                String.class,
                "bob-unfrozen-add"
        );
        assertNull(dbSenderName);
    }

    @Test
    void corsPreflightAllowsIndependentFrontendOrigin() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/auth/login")
                        .header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Content-Type,Authorization,Idempotency-Key"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }
}
