package com.paysplit.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.paysplit.api.auth.AccountActionService;
import com.paysplit.api.deposits.DepositService;
import com.paysplit.api.kyc.KycSessionEntity;
import com.paysplit.api.kyc.KycSessionRepository;
import com.paysplit.api.user.AppUserRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class PaySplitWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DepositService depositService;

    @Autowired
    private AppUserRepository users;

    @Autowired
    private KycSessionRepository kycSessions;

    @MockBean
    private AccountActionService accountActions;

    @Test
    void userCanCreateRulesPreviewAndSimulateAnIdempotentDeposit() throws Exception {
        String email = "workflow-" + UUID.randomUUID() + "@example.test";
        String token = register(email);
        approveKyc(email);

        MvcResult fixedRuleResult = mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Emergency savings",
                                  "type": "FIXED",
                                  "value": 1000000,
                                  "priority": 1,
                                  "enabled": true,
                                  "destinationType": "LABEL",
                                  "destinationReference": null
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.value").value(1000000))
                .andReturn();
        String fixedRuleId = objectMapper.readTree(
                fixedRuleResult.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Giving",
                                  "type": "PERCENTAGE",
                                  "value": 1000,
                                  "priority": 2,
                                  "enabled": true,
                                  "destinationType": "LABEL",
                                  "destinationReference": null
                                }
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/allocations/preview")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"depositAmountMinor": 10000000}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAllocatedMinor").value(2000000))
                .andExpect(jsonPath("$.remainingMinor").value(8000000))
                .andExpect(jsonPath("$.allocations.length()").value(2));

        MvcResult firstDeposit = mockMvc.perform(post("/api/v1/deposits/simulate")
                        .header("Authorization", bearer(token))
                        .header("Idempotency-Key", "workflow-deposit-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountMinor": 10000000, "currency": "NGN"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SIMULATED"))
                .andExpect(jsonPath("$.totalAllocatedMinor").value(2000000))
                .andExpect(jsonPath("$.allocations.length()").value(2))
                .andReturn();

        JsonNode firstBody = objectMapper.readTree(firstDeposit.getResponse().getContentAsString());
        String depositId = firstBody.get("id").asText();

        mockMvc.perform(post("/api/v1/deposits/simulate")
                        .header("Authorization", bearer(token))
                        .header("Idempotency-Key", "workflow-deposit-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountMinor": 10000000, "currency": "NGN"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(depositId));

        mockMvc.perform(post("/api/v1/deposits/simulate")
                        .header("Authorization", bearer(token))
                        .header("Idempotency-Key", "workflow-deposit-001")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountMinor": 11000000, "currency": "NGN"}
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(delete("/api/v1/rules/" + fixedRuleId)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNoContent());

        MvcResult history = mockMvc.perform(get("/api/v1/deposits")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].allocations.length()").value(2))
                .andReturn();

        JsonNode historyBody = objectMapper.readTree(history.getResponse().getContentAsString());
        boolean deletedRuleEntryWasPreserved = false;
        for (JsonNode allocation : historyBody.get(0).get("allocations")) {
            if (allocation.get("ruleId").isNull()) {
                deletedRuleEntryWasPreserved = true;
                break;
            }
        }
        org.junit.jupiter.api.Assertions.assertTrue(
                deletedRuleEntryWasPreserved,
                "Deleting a rule must not delete its historical allocation entry."
        );
    }

    @Test
    void usersCannotReadOrDeleteAnotherUsersRules() throws Exception {
        String ownerToken = register("owner-" + UUID.randomUUID() + "@example.test");
        MvcResult ruleResult = mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", bearer(ownerToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Private savings",
                                  "type": "FIXED",
                                  "value": 500000,
                                  "priority": 1,
                                  "enabled": true,
                                  "destinationType": "LABEL",
                                  "destinationReference": null
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();
        String ruleId = objectMapper.readTree(
                ruleResult.getResponse().getContentAsString()).get("id").asText();

        String otherToken = register("other-" + UUID.randomUUID() + "@example.test");

        mockMvc.perform(get("/api/v1/rules")
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(delete("/api/v1/rules/" + ruleId)
                        .header("Authorization", bearer(otherToken)))
                .andExpect(status().isNotFound());
    }


    @Test
    void salaryScheduleTracksVerifiedDepositsAndManualRunsIdempotently() throws Exception {
        String email = "salary-cycle-" + UUID.randomUUID() + "@example.test";
        String token = register(email);
        approveKyc(email);
        LocalDate nextPayDate = LocalDate.now(ZoneId.of("Africa/Lagos")).plusDays(7);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/salary-schedule")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SchedulePayload("MONTHLY", nextPayDate, 10000000L, true, "Monthly payroll"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.frequency").value("MONTHLY"))
                .andExpect(jsonPath("$.nextPayDate").value(nextPayDate.toString()))
                .andExpect(jsonPath("$.notes").value("Monthly payroll"));

        mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Emergency savings","type":"FIXED","value":1000000,
                                 "priority":1,"enabled":true,"destinationType":"LABEL","destinationReference":null}
                                """))
                .andExpect(status().isCreated());

        depositService.recordFlutterwaveDeposit(email, "salary-test-" + UUID.randomUUID(), 10000000L);

        mockMvc.perform(get("/api/v1/salary-cycles").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].executionType").value("VERIFIED_DEPOSIT"))
                .andExpect(jsonPath("$[0].amountMinor").value(10000000));

        String idempotencyKey = "salary-cycle-run-" + UUID.randomUUID();
        MvcResult firstRun = mockMvc.perform(post("/api/v1/salary-cycles/run-now")
                        .header("Authorization", bearer(token))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":5000000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.executionType").value("MANUAL"))
                .andExpect(jsonPath("$.amountMinor").value(5000000))
                .andReturn();
        String cycleId = objectMapper.readTree(firstRun.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(post("/api/v1/salary-cycles/run-now")
                        .header("Authorization", bearer(token))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":5000000}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(cycleId));

        mockMvc.perform(post("/api/v1/salary-cycles/run-now")
                        .header("Authorization", bearer(token))
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":6000000}"))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/salary-cycles").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(get("/api/v1/salary-schedule").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nextPayDate").value(nextPayDate.plusMonths(2).toString()));
    }

    @Test
    void unverifiedUsersCanConfigureDraftRulesButCannotExecuteSplits() throws Exception {
        String email = "draft-rule-" + UUID.randomUUID() + "@example.test";
        String token = register(email);

        MvcResult created = mockMvc.perform(post("/api/v1/rules")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Emergency savings","type":"FIXED","value":1000000,
                                 "priority":1,"enabled":true,"destinationType":"LABEL","destinationReference":null}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.enabled").value(false))
                .andReturn();
        String ruleId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/rules/" + ruleId)
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Emergency savings","type":"FIXED","value":1000000,
                                 "priority":1,"enabled":true,"destinationType":"LABEL","destinationReference":null}
                                """))
                .andExpect(status().isForbidden());

        var deposit = depositService.recordFlutterwaveDeposit(email,
                "pre-kyc-" + UUID.randomUUID(), 10000000L);
        org.junit.jupiter.api.Assertions.assertEquals(0, deposit.totalAllocatedMinor());
        org.junit.jupiter.api.Assertions.assertEquals(10000000L, deposit.remainingMinor());

        LocalDate nextPayDate = LocalDate.now(ZoneId.of("Africa/Lagos")).plusDays(7);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/salary-schedule")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SchedulePayload("MONTHLY", nextPayDate, 10000000L, true, null))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/salary-cycles/run-now")
                        .header("Authorization", bearer(token))
                        .header("Idempotency-Key", "unverified-run-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":5000000}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void salaryScheduleRejectsPastPayDates() throws Exception {
        String token = register("salary-date-" + UUID.randomUUID() + "@example.test");
        LocalDate yesterday = LocalDate.now(ZoneId.of("Africa/Lagos")).minusDays(1);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/v1/salary-schedule")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new SchedulePayload("MONTHLY", yesterday, null, true, null))))
                .andExpect(status().isBadRequest());
    }

    private record SchedulePayload(String frequency, LocalDate nextPayDate,
            Long expectedAmountMinor, boolean active, String notes) {}

    private void approveKyc(String email) {
        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        KycSessionEntity session = new KycSessionEntity(user.getId(), "TEST-KYC-" + UUID.randomUUID());
        session.updateStatus("APPROVED");
        kycSessions.save(session);
    }

    private String register(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .with(request -> {
                            request.setRemoteAddr("127.0.0." + (Math.floorMod(UUID.randomUUID().hashCode(), 250) + 1));
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new RegisterPayload("Integration Test", email, "very-secure-password"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode registration = objectMapper.readTree(result.getResponse().getContentAsString());
        org.junit.jupiter.api.Assertions.assertTrue(registration.hasNonNull("message"));
        org.junit.jupiter.api.Assertions.assertFalse(registration.has("accessToken"));

        var user = users.findByEmailIgnoreCase(email).orElseThrow();
        user.markEmailVerified();
        users.save(user);

        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                        .with(request -> {
                            request.setRemoteAddr("127.0.0." + (Math.floorMod(UUID.randomUUID().hashCode(), 250) + 1));
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginPayload(email, "very-secure-password"))))
                .andExpect(status().isOk()).andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }

    private record RegisterPayload(String fullName, String email, String password) {
    }

    private record LoginPayload(String email, String password) {
    }
}
