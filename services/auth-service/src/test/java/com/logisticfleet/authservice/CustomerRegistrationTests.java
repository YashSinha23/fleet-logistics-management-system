package com.logisticfleet.authservice;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class CustomerRegistrationTests {
    @Autowired private JdbcTemplate jdbc;
    private MockMvc mvc;
    private final String email = UUID.randomUUID() + "@example.test";

    @BeforeEach
    void setup(@Autowired WebApplicationContext context,
               @Autowired @Qualifier("springSecurityFilterChain") Filter security) {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    private String payload(String extra) {
        return """
                {"email":" %s ","password":"ExamplePassphrase123!"%s}
                """.formatted(email.toUpperCase(java.util.Locale.ROOT), extra);
    }

    @Test
    void storesTrimmedNameAndRejectsDuplicateWithoutChangingIt() throws Exception {
        String name = "María O'Connor " + "李".repeat(135);
        String body = payload(",\"fullName\":\"  " + name + "  \",\"role\":\"ADMIN\"");
        mvc.perform(post("/api/v1/auth/register").contentType("application/json").content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.role").value("CUSTOMER"))
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty());

        mvc.perform(post("/api/v1/auth/register").contentType("application/json")
                        .content(payload(",\"fullName\":\"Other Name\"")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.accessToken").doesNotExist());
        assertEquals(name, jdbc.queryForObject(
                "SELECT full_name FROM users WHERE email = ?", String.class, email));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ",\"fullName\":null", ",\"fullName\":\"\"",
            ",\"fullName\":\"  \\t  \"", "tooLong"})
    void invalidNameDoesNotCreateAccount(String field) throws Exception {
        if (field.equals("tooLong")) {
            field = ",\"fullName\":\"" + "a".repeat(151) + "\"";
        }
        mvc.perform(post("/api/v1/auth/register").contentType("application/json")
                        .content(payload(field)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.accessToken").doesNotExist());
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM users WHERE email = ?", Integer.class, email));
    }
}
