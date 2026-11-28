package lk.finora.api.staff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import jakarta.persistence.EntityManager;
import java.util.HashMap;
import java.util.Map;
import lk.finora.api.support.IntegrationTest;
import lk.finora.api.user.Role;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.ResultActions;

/** T72 (D66, D74): ADMIN creates ACTIVE STAFF with a password; staff sign in like everyone else. */
@ExtendWith(OutputCaptureExtension.class)
class StaffProvisioningControllerTest extends IntegrationTest {
    private static final String STAFF = "/api/v1/admin/staff";
    private static final String LOGIN = "/api/v1/auth/login";
    private static final String EMAIL = "staff-fixture@example.test";
    private static final String PASSWORD = "Synthetic9-staff-pass";

    @Autowired private EntityManager entities;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    @Test void onlyAdminCreatesStaff() throws Exception {
        send(STAFF, staff(EMAIL, PASSWORD), null).andExpect(status().isUnauthorized());
        for (Role role : new Role[]{Role.USER, Role.STAFF}) {
            send(STAFF, staff(EMAIL, PASSWORD), tokenFor(createUser(role))).andExpect(status().isForbidden());
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, EMAIL)).isZero();
    }

    @Test void weakOrLongPasswordAndBadFieldsAre400() throws Exception {
        String admin = tokenFor(createUser(Role.ADMIN));
        for (String weak : new String[]{"short9", "lettersonly", "123456789", "a1" + "x".repeat(71), "a1" + "ම".repeat(30)}) {
            send(STAFF, staff(EMAIL, weak), admin).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        send(STAFF, staff("not-an-email", PASSWORD), admin).andExpect(status().isBadRequest());
        var noName = staff(EMAIL, PASSWORD);
        noName.put("fullName", " ");
        send(STAFF, noName, admin).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, EMAIL)).isZero();
    }

    @Test void createdStaffIsActiveSignsInAndPasswordNeverLeaves(CapturedOutput output) throws Exception {
        var admin = createUser(Role.ADMIN);
        var body = send(STAFF, staff("Staff-Fixture@Example.TEST", PASSWORD), tokenFor(admin))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn().getResponse().getContentAsString();
        var created = jsonMapper.readTree(body);
        assertThat(created.propertyNames()).containsExactlyInAnyOrder("id", "email", "fullName", "status");
        long id = created.get("id").asLong();
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id);
        assertThat(hash).isNotEqualTo(PASSWORD);
        assertThat(encoder.matches(PASSWORD, hash)).isTrue();
        assertThat(jdbc.queryForMap("SELECT actor_id, action, target_type, target_id FROM audit_events "
                + "WHERE action = 'STAFF_CREATED' AND target_id = ?", id))
                .containsEntry("actor_id", admin.getId()).containsEntry("target_type", "STAFF");

        entities.clear();
        var login = send(LOGIN, Map.of("email", EMAIL, "password", PASSWORD), null).andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("STAFF")).andReturn().getResponse().getContentAsString();
        String access = jsonMapper.readTree(login).get("accessToken").asString();
        mockMvc.perform(get("/api/v1/staff/stats").header("Authorization", "Bearer " + access))
                .andExpect(status().isOk());
        var list = mockMvc.perform(get(STAFF).header("Authorization", "Bearer " + tokenFor(admin)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(list).contains(EMAIL).doesNotContain(PASSWORD).doesNotContain("pending");
        assertThat(body).doesNotContain(PASSWORD);
        assertThat(output.getAll()).doesNotContain(PASSWORD);
    }

    @Test void duplicateEmailIs409WhateverTheRole() throws Exception {
        String admin = tokenFor(createUser(Role.ADMIN));
        send(STAFF, staff(EMAIL, PASSWORD), admin).andExpect(status().isCreated());
        send(STAFF, staff(EMAIL.toUpperCase(), PASSWORD), admin).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONFLICT"));
        var user = createUser(Role.USER);
        send(STAFF, staff(user.getEmail(), PASSWORD), admin).andExpect(status().isConflict());
    }

    @Test void disabledStaffGetsTheSameSignInErrorAsADisabledUser() throws Exception {
        var admin = tokenFor(createUser(Role.ADMIN));
        long id = jsonMapper.readTree(send(STAFF, staff(EMAIL, PASSWORD), admin).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        jdbc.update("INSERT INTO users (email, full_name, password_hash, role, status) VALUES (?, 'Synthetic', ?, 'USER', 'DISABLED')",
                "disabled-user@example.test", encoder.encode(PASSWORD));
        mockMvc.perform(patch(STAFF + "/" + id).header("Authorization", "Bearer " + admin)
                .contentType("application/json").content(json(Map.of("enabled", false))))
                .andExpect(status().isNoContent());
        entities.flush();
        entities.clear();
        String staffError = send(LOGIN, Map.of("email", EMAIL, "password", PASSWORD), null)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
                .andReturn().getResponse().getContentAsString();
        String userError = send(LOGIN, Map.of("email", "disabled-user@example.test", "password", PASSWORD), null)
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(jsonMapper.readTree(staffError).get("message"))
                .isEqualTo(jsonMapper.readTree(userError).get("message"));
    }

    @Test void disableThenEnableDoesNotResurrectSessions() throws Exception {
        var admin = tokenFor(createUser(Role.ADMIN));
        long id = jsonMapper.readTree(send(STAFF, staff(EMAIL, PASSWORD), admin).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString()).get("id").asLong();
        entities.clear();
        var tokens = jsonMapper.readTree(send(LOGIN, Map.of("email", EMAIL, "password", PASSWORD), null)
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        String access = tokens.get("accessToken").asString();
        String refresh = tokens.get("refreshToken").asString();
        mockMvc.perform(patch(STAFF + "/" + id).header("Authorization", "Bearer " + access)
                .contentType("application/json").content(json(Map.of("enabled", true))))
                .andExpect(status().isForbidden());
        setEnabled(admin, id, false);
        mockMvc.perform(get("/api/v1/staff/stats").header("Authorization", "Bearer " + access))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        setEnabled(admin, id, true);
        mockMvc.perform(get("/api/v1/staff/stats").header("Authorization", "Bearer " + access))
                .andExpect(status().isUnauthorized());
        send("/api/v1/auth/refresh", Map.of("refreshToken", refresh), null).andExpect(status().isUnauthorized());
        var user = createUser(Role.USER);
        mockMvc.perform(patch(STAFF + "/" + user.getId()).header("Authorization", "Bearer " + admin)
                .contentType("application/json").content(json(Map.of("enabled", false))))
                .andExpect(status().isNotFound());
    }

    @Test void retiredActivationRoutesAreGone() throws Exception {
        String admin = tokenFor(createUser(Role.ADMIN));
        var staffUser = createUser(Role.STAFF);
        send(STAFF + "/" + staffUser.getId() + "/activation", Map.of(), admin).andExpect(status().isNotFound());
        send("/api/v1/auth/staff/activate", Map.of("email", EMAIL, "temporaryPassword", "x".repeat(32),
                "password", PASSWORD), null).andExpect(status().isNotFound());
    }

    private void setEnabled(String admin, long id, boolean enabled) throws Exception {
        mockMvc.perform(patch(STAFF + "/" + id).header("Authorization", "Bearer " + admin)
                .contentType("application/json").content(json(Map.of("enabled", enabled))))
                .andExpect(status().isNoContent());
        entities.flush();
        entities.clear();
    }

    private static Map<String, Object> staff(String email, String password) {
        Map<String, Object> body = new HashMap<>();
        body.put("email", email);
        body.put("fullName", "Synthetic Staff");
        body.put("password", password);
        return body;
    }

    private ResultActions send(String path, Object value, String token) throws Exception {
        var call = post(path).contentType("application/json").content(json(value));
        if (token != null) call.header("Authorization", "Bearer " + token);
        return mockMvc.perform(call);
    }
}
