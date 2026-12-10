package com.paysplit.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
class AccountSettingsIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    @Test
    void profileAndNotificationPreferencesArePrivateAndPersisted() throws Exception {
        String token = register("settings-" + UUID.randomUUID() + "@example.test");
        mvc.perform(put("/api/v1/profile").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Ada Bello","phone":"+2348012345678",
                                 "countryCode":"NG","currency":"NGN","employerName":"Example Ltd"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Ada Bello"))
                .andExpect(jsonPath("$.employerName").value("Example Ltd"))
                .andExpect(jsonPath("$.emailVerified").value(true));

        mvc.perform(get("/api/v1/profile").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("+2348012345678"));

        mvc.perform(put("/api/v1/notification-preferences").header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"inAppEnabled":true,"emailEnabled":false,"smsEnabled":true}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inAppEnabled").value(true))
                .andExpect(jsonPath("$.smsEnabled").value(true));

        mvc.perform(get("/api/v1/notification-preferences").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.smsEnabled").value(true));
    }

    @Test
    void passwordChangeRequiresCurrentPasswordAndRevokesOldTokens() throws Exception {
        String email = "password-" + UUID.randomUUID() + "@example.test";
        String oldToken = register(email);

        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(oldToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"wrong-password","newPassword":"a-new-very-secure-password"}
                                """))
                .andExpect(status().isBadRequest());

        mvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(oldToken))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"very-secure-password","newPassword":"a-new-very-secure-password"}
                                """))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/profile").header("Authorization", bearer(oldToken)))
                .andExpect(status().isUnauthorized());

        MvcResult login = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new LoginPayload(email, "a-new-very-secure-password"))))
                .andExpect(status().isOk()).andReturn();
        String newToken = mapper.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
        mvc.perform(get("/api/v1/profile").header("Authorization", bearer(newToken)))
                .andExpect(status().isOk());
    }

    private String register(String email) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(new RegisterPayload("Integration Test", email, "very-secure-password"))))
                .andExpect(status().isCreated()).andReturn();
        JsonNode json = mapper.readTree(result.getResponse().getContentAsString());
        return json.get("accessToken").asText();
    }
    private String bearer(String token) { return "Bearer " + token; }
    private record RegisterPayload(String fullName, String email, String password) {}
    private record LoginPayload(String email, String password) {}
}
