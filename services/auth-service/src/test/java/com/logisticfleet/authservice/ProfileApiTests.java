package com.logisticfleet.authservice;

import com.logisticfleet.authservice.auth.JwtTokenService;
import com.logisticfleet.authservice.user.UserAccount;
import com.logisticfleet.authservice.user.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ProfileApiTests {
    private static final String ME = "/api/v1/auth/me";
    @Autowired private UserRepository users;
    @Autowired private EntityManager em;
    @Autowired private JwtTokenService tokens;
    @Autowired private JdbcTemplate jdbc;
    private MockMvc mvc;
    private UserAccount owner;
    private String bearer;

    @BeforeEach
    void setup(@Autowired WebApplicationContext context,
               @Autowired @Qualifier("springSecurityFilterChain") Filter security) {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        owner = create(null);
        bearer = "Bearer " + tokens.issue(owner).accessToken();
    }

    private UserAccount create(String name) {
        return users.saveAndFlush(new UserAccount(UUID.randomUUID() + "@example.test", "test-hash", name));
    }

    @Test
    void legacyCustomerCanSetNameButCannotSelectAnotherAccountOrChangeCredentials() throws Exception {
        var other = create("Other");
        mvc.perform(get(ME).header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$.profileComplete").value(false))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        String body = """
                {"fullName":"  María Rivera  ","id":"%s","email":"changed@example.test","role":"ADMIN"}
                """.formatted(other.getId());
        mvc.perform(patch(ME).header("Authorization", bearer).contentType("application/json").content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("María Rivera"))
                .andExpect(jsonPath("$.profileComplete").value(true))
                .andExpect(jsonPath("$.id").value(owner.getId().toString()))
                .andExpect(jsonPath("$.email").value(owner.getEmail()));
        em.flush();
        em.clear();
        mvc.perform(get(ME).header("Authorization", bearer))
                .andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("María Rivera"));
        assertEquals("Other", users.findById(other.getId()).orElseThrow().getFullName());
        var saved = users.findById(owner.getId()).orElseThrow();
        assertEquals("CUSTOMER", saved.getRole().name());
        assertEquals("test-hash", saved.getPasswordHash());
        assertTrue(saved.getUpdatedAt().isAfter(saved.getCreatedAt()));
    }

    @Test
    void enforcesNameBoundaryAndPreservesNameAfterRejectedInput() throws Exception {
        var name = "李".repeat(150);
        mvc.perform(patch(ME).header("Authorization", bearer).contentType("application/json")
                .content("{\"fullName\":\"" + name + "\"}")).andExpect(status().isOk());
        for (String body : new String[]{"{}", "{\"fullName\":null}", "{\"fullName\":\"  \"}",
                "{\"fullName\":\"" + name + "x\"}"}) {
            mvc.perform(patch(ME).header("Authorization", bearer).contentType("application/json")
                    .content(body)).andExpect(status().isBadRequest());
        }
        assertEquals(name, owner.getFullName());
    }

    @Test
    void requiresValidAuthenticationAndEnabledAccount() throws Exception {
        mvc.perform(get(ME)).andExpect(status().isUnauthorized());
        mvc.perform(patch(ME)).andExpect(status().isUnauthorized());
        mvc.perform(get(ME).header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        jdbc.update("UPDATE users SET enabled=false WHERE id=?", owner.getId());
        em.clear();
        mvc.perform(get(ME).header("Authorization", bearer)).andExpect(status().isForbidden());
        mvc.perform(patch(ME).header("Authorization", bearer).contentType("application/json")
                .content("{\"fullName\":\"Change\"}")).andExpect(status().isForbidden());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "DISPATCHER"})
    void rejectsChangedRoleAndNonCustomerTokens(String role) throws Exception {
        jdbc.update("UPDATE users SET role=? WHERE id=?", role, owner.getId());
        em.clear();
        mvc.perform(get(ME).header("Authorization", bearer)).andExpect(status().isForbidden());
        String current = "Bearer " + tokens.issue(users.findById(owner.getId()).orElseThrow()).accessToken();
        mvc.perform(get(ME).header("Authorization", current)).andExpect(status().isForbidden());
        mvc.perform(patch(ME).header("Authorization", current)).andExpect(status().isForbidden());
    }
}
