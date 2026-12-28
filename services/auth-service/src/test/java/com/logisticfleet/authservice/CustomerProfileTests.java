package com.logisticfleet.authservice;

import com.logisticfleet.authservice.user.UserAccount;
import com.logisticfleet.authservice.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import javax.sql.DataSource;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class CustomerProfileTests {

    @Autowired private DataSource dataSource;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private UserRepository users;
    @Autowired private EntityManager entityManager;

    @Test
    void upgradePreservesAllRolesAndDoesNotRepeat() {
        String schema = "profile_" + UUID.randomUUID().toString().replace("-", "");
        jdbc.execute("CREATE SCHEMA " + schema);
        try {
            Flyway.configure().dataSource(dataSource).schemas(schema).target("1").load().migrate();
            String table = schema + ".users";
            for (String role : new String[]{"CUSTOMER", "ADMIN", "DISPATCHER"}) {
                jdbc.update("INSERT INTO " + table + " (id,email,password_hash,role) VALUES (?,?,?,?)",
                        UUID.randomUUID(), role + "@example.test", "test-hash", role);
            }
            String originalColumns = "SELECT id,email,password_hash,role,enabled,created_at,updated_at FROM "
                    + table + " ORDER BY role";
            var before = jdbc.queryForList(originalColumns);
            Flyway flyway = Flyway.configure().dataSource(dataSource).schemas(schema).load();
            flyway.migrate();
            assertEquals(before, jdbc.queryForList(originalColumns));
            assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM " + table
                    + " WHERE full_name IS NULL", Integer.class));
            assertEquals(0, flyway.migrate().migrationsExecuted);
        } finally {
            jdbc.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    @Test
    @Transactional
    void readsOptionalNameAndAcceptsInternationalNamesAtLimit() {
        var account = users.saveAndFlush(new UserAccount(UUID.randomUUID() + "@example.test", "test-hash"));
        entityManager.clear();
        assertNull(users.findById(account.getId()).orElseThrow().getFullName());
        String name = "María O'Connor " + "李".repeat(135);
        assertEquals(150, name.length());
        jdbc.update("UPDATE users SET full_name = ? WHERE id = ?", name, account.getId());
        entityManager.clear();
        assertEquals(name, users.findById(account.getId()).orElseThrow().getFullName());
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE users SET full_name = ? WHERE id = ?", name + "x", account.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\t\n "})
    @Transactional
    void rejectsBlankNames(String name) {
        var account = users.saveAndFlush(new UserAccount(UUID.randomUUID() + "@example.test", "test-hash"));
        var error = assertThrows(DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE users SET full_name = ? WHERE id = ?", name, account.getId()));
        assertTrue(error.getMostSpecificCause().getMessage().contains("ck_users_full_name_nonblank"));
    }
}
