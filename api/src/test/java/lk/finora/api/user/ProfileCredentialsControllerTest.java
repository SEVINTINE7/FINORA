package lk.finora.api.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import lk.finora.api.support.IntegrationTest;

/** T74/D78: change password and change email through the real endpoints, with committed requests and a fake mail sink. */
@ExtendWith(OutputCaptureExtension.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProfileCredentialsControllerTest extends IntegrationTest {
    private static final String OLD = "Original-Synthetic9";
    private static final String NEW = "Replacement-Synthetic8";
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @MockitoBean ProfileChangeMailer mailer;
    private final List<Long> users = new ArrayList<>();
    private final List<Mail> codes = new CopyOnWriteArrayList<>();
    private final List<Mail> notices = new CopyOnWriteArrayList<>();

    @BeforeEach void captureMail() {
        doAnswer(call -> {
            codes.add(new Mail(call.getArgument(0), call.getArgument(1), call.getArgument(2)));
            return null;
        }).when(mailer).sendCode(anyString(), anyString(), anyString());
        doAnswer(call -> {
            notices.add(new Mail(call.getArgument(0), call.getArgument(1), null));
            return null;
        }).when(mailer).sendNotice(anyString(), anyString());
    }

    @AfterEach void cleanSyntheticAccounts() {
        for (long id : users) {
            jdbc.update("DELETE FROM audit_events WHERE target_type = 'USER' AND target_id = ?", id);
            jdbc.update("DELETE FROM users WHERE id = ?", id);
        }
    }

    // ---------- helpers ----------

    private String newEmail() { return "t74-" + UUID.randomUUID() + "@example.test"; }

    private String register(String email, String language) throws Exception {
        String body = postJson("/api/v1/auth/register", null, Map.of("email", email, "password", OLD,
                "fullName", "Synthetic T74", "language", language, "over18", true, "consentVersion", "1.0"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        users.add(jsonMapper.readTree(body).get("userId").asLong());
        return email;
    }

    private Session login(String email, String password) throws Exception {
        String body = postJson("/api/v1/auth/login", null, Map.of("email", email, "password", password))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return new Session(jsonMapper.readTree(body).get("accessToken").asString(),
                jsonMapper.readTree(body).get("refreshToken").asString());
    }

    private ResultActions postJson(String path, String token, Object body) throws Exception {
        var request = post(path).contentType(MediaType.APPLICATION_JSON).content(json(body));
        if (token != null) request.header("Authorization", "Bearer " + token);
        return mockMvc.perform(request);
    }

    private ResultActions changePassword(Session s, String current, String next) throws Exception {
        return postJson("/api/v1/me/password", s.access(), Map.of("currentPassword", current, "newPassword", next));
    }

    private ResultActions requestEmail(Session s, String email, String password) throws Exception {
        return postJson("/api/v1/me/email", s.access(), Map.of("newEmail", email, "password", password));
    }

    private ResultActions confirmEmail(Session s, String email, String code) throws Exception {
        return postJson("/api/v1/me/email/confirm", s.access(), Map.of("newEmail", email, "code", code));
    }

    private long id(String email) { return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email); }
    private String latestCode(String email) {
        return codes.stream().filter(m -> m.to().equals(email)).reduce((a, b) -> b).orElseThrow().code();
    }
    private int pendingCodes(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM email_change_codes WHERE user_id = ?", Integer.class, id);
    }
    private String wrong(String code) { return "000000".equals(code) ? "000001" : "000000"; }

    private static void error(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    // ---------- T74.2 change password ----------

    @Test void changePasswordSignsOutEveryDeviceAndAudits(CapturedOutput output) throws Exception {
        String email = register(newEmail(), "EN");
        Session phone = login(email, OLD);
        Session tablet = login(email, OLD);
        requestEmail(phone, newEmail(), OLD).andExpect(status().isAccepted());
        assertThat(pendingCodes(id(email))).isOne();

        changePassword(phone, OLD, NEW).andExpect(status().isNoContent());

        for (Session s : List.of(phone, tablet)) {
            mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + s.access()))
                    .andExpect(status().isUnauthorized());
            postJson("/api/v1/auth/refresh", null, Map.of("refreshToken", s.refresh()))
                    .andExpect(status().isUnauthorized());
        }
        error(postJson("/api/v1/auth/login", null, Map.of("email", email, "password", OLD)), 401, "INVALID_CREDENTIALS");
        login(email, NEW);
        assertThat(pendingCodes(id(email))).isZero(); // D78: a password change drops a pending email change
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE action = 'PASSWORD_CHANGED' "
                + "AND actor_id = ? AND target_id = ? AND reason IS NULL", Integer.class, id(email), id(email))).isOne();
        assertThat(output.getAll()).doesNotContain(OLD, NEW);
    }

    @Test void wrongCurrentPasswordAndInvalidNewPasswordChangeNothing() throws Exception {
        String email = register(newEmail(), "EN");
        Session s = login(email, OLD);
        error(changePassword(s, "Wrong-Synthetic1", NEW), 400, "INVALID_CREDENTIALS");
        error(changePassword(s, OLD, "short1"), 400, "VALIDATION_ERROR");
        error(changePassword(s, OLD, "lettersonlypassword"), 400, "VALIDATION_ERROR");
        error(changePassword(s, OLD, OLD), 400, "VALIDATION_ERROR");
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + s.access())).andExpect(status().isOk());
        login(email, OLD);
    }

    @Test void wrongPasswordsOnBothEndpointsShareFivePerFifteenMinutes() throws Exception {
        String email = register(newEmail(), "EN");
        Session s = login(email, OLD);
        for (int i = 0; i < 3; i++) error(changePassword(s, "Wrong-Synthetic1", NEW), 400, "INVALID_CREDENTIALS");
        for (int i = 0; i < 2; i++) error(requestEmail(s, newEmail(), "Wrong-Synthetic1"), 400, "INVALID_CREDENTIALS");
        error(changePassword(s, OLD, NEW), 429, "TOO_MANY_REQUESTS");
        error(requestEmail(s, newEmail(), OLD), 429, "TOO_MANY_REQUESTS");

        // Failures older than 15 minutes no longer count.
        jdbc.update("UPDATE credential_failures SET failed_at = UTC_TIMESTAMP(6) - INTERVAL 16 MINUTE WHERE user_id = ?",
                id(email));
        changePassword(s, OLD, NEW).andExpect(status().isNoContent());
    }

    // ---------- T74.3 change email ----------

    @Test void emailChangeConfirmsWithCodeKeepsSessionAndNotifiesOldAddress(CapturedOutput output) throws Exception {
        String email = register(newEmail(), "SI");
        long id = id(email);
        Session s = login(email, OLD);
        String target = newEmail();

        requestEmail(s, target.toUpperCase(Locale.ROOT), OLD).andExpect(status().isAccepted());
        assertThat(codes).hasSize(1);
        Mail mail = codes.get(0);
        assertThat(mail.to()).isEqualTo(target);
        assertThat(mail.language()).isEqualTo("SI");
        assertThat(mail.code()).matches("[0-9]{6}");
        String hash = jdbc.queryForObject("SELECT code_hash FROM email_change_codes WHERE user_id = ?", String.class, id);
        assertThat(hash).isNotEqualTo(mail.code());
        assertThat(encoder.matches(mail.code(), hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT TIMESTAMPDIFF(SECOND, created_at, expires_at) FROM email_change_codes "
                + "WHERE user_id = ?", Integer.class, id)).isEqualTo(900);
        assertThat(notices).isEmpty();

        confirmEmail(s, target, mail.code()).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(target))
                .andExpect(jsonPath("$.fullName").value("Synthetic T74"));

        assertThat(notices).containsExactly(new Mail(email, "SI", null));
        mockMvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + s.access()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.email").value(target));
        postJson("/api/v1/auth/refresh", null, Map.of("refreshToken", s.refresh())).andExpect(status().isOk());
        login(target, OLD);
        error(postJson("/api/v1/auth/login", null, Map.of("email", email, "password", OLD)), 401, "INVALID_CREDENTIALS");
        assertThat(pendingCodes(id)).isZero();
        error(confirmEmail(s, target, mail.code()), 400, "INVALID_EMAIL_CODE"); // single use
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM audit_events WHERE action = 'EMAIL_CHANGED' "
                + "AND actor_id = ? AND target_id = ? AND reason IS NULL", Integer.class, id, id)).isOne();
        assertThat(output.getAll()).doesNotContain(mail.code(), hash, OLD);
    }

    @Test void requestRejectsWrongPasswordSameEmailAndTakenEmail() throws Exception {
        String email = register(newEmail(), "EN");
        String other = register(newEmail(), "EN");
        Session s = login(email, OLD);
        error(requestEmail(s, newEmail(), "Wrong-Synthetic1"), 400, "INVALID_CREDENTIALS");
        error(requestEmail(s, email.toUpperCase(Locale.ROOT), OLD), 400, "VALIDATION_ERROR");
        error(requestEmail(s, "not-an-email", OLD), 400, "VALIDATION_ERROR");
        error(requestEmail(s, other, OLD), 409, "EMAIL_TAKEN");
        assertThat(codes).isEmpty();
        assertThat(pendingCodes(id(email))).isZero();
    }

    @Test void confirmRejectsAnAddressTakenAfterTheCodeWasSent() throws Exception {
        String email = register(newEmail(), "EN");
        Session s = login(email, OLD);
        String target = newEmail();
        requestEmail(s, target, OLD).andExpect(status().isAccepted());
        register(target, "EN");
        error(confirmEmail(s, target, latestCode(target)), 409, "EMAIL_TAKEN");
        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id(email))).isEqualTo(email);
        assertThat(notices).isEmpty();
    }

    @Test void codeIsReplacedAndLockedAfterFiveWrongTries() throws Exception {
        String email = register(newEmail(), "EN");
        long id = id(email);
        Session s = login(email, OLD);
        String target = newEmail();
        requestEmail(s, target, OLD).andExpect(status().isAccepted());
        String old = latestCode(target);
        requestEmail(s, target, OLD).andExpect(status().isAccepted());
        String active = latestCode(target);
        assertThat(pendingCodes(id)).isOne();
        if (!old.equals(active)) error(confirmEmail(s, target, old), 400, "INVALID_EMAIL_CODE");
        else error(confirmEmail(s, target, wrong(active)), 400, "INVALID_EMAIL_CODE");

        error(confirmEmail(s, newEmail(), active), 400, "INVALID_EMAIL_CODE"); // other address counts as a try
        error(confirmEmail(s, target, "12ab56"), 400, "INVALID_EMAIL_CODE");
        error(confirmEmail(s, target, wrong(active)), 400, "INVALID_EMAIL_CODE");
        assertThat(jdbc.queryForObject("SELECT attempts FROM email_change_codes WHERE user_id = ?", Integer.class, id))
                .isEqualTo(4);
        error(confirmEmail(s, target, wrong(active)), 400, "INVALID_EMAIL_CODE");
        assertThat(pendingCodes(id)).isZero();
        error(confirmEmail(s, target, active), 400, "INVALID_EMAIL_CODE");
        assertThat(jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, id)).isEqualTo(email);
    }

    @Test void expiredCodeIsRejectedAndRemoved() throws Exception {
        String email = register(newEmail(), "EN");
        Session s = login(email, OLD);
        String target = newEmail();
        requestEmail(s, target, OLD).andExpect(status().isAccepted());
        jdbc.update("UPDATE email_change_codes SET expires_at = UTC_TIMESTAMP(6) - INTERVAL 1 SECOND WHERE user_id = ?",
                id(email));
        error(confirmEmail(s, target, latestCode(target)), 400, "INVALID_EMAIL_CODE");
        assertThat(pendingCodes(id(email))).isZero();
    }

    @Test void atMostThreeCodesPerHour() throws Exception {
        String email = register(newEmail(), "EN");
        Session s = login(email, OLD);
        for (int i = 0; i < 3; i++) requestEmail(s, newEmail(), OLD).andExpect(status().isAccepted());
        error(requestEmail(s, newEmail(), OLD), 429, "TOO_MANY_REQUESTS");
        assertThat(codes).hasSize(3);
        jdbc.update("UPDATE email_change_issuances SET issued_at = UTC_TIMESTAMP(6) - INTERVAL 61 MINUTE WHERE user_id = ?",
                id(email));
        requestEmail(s, newEmail(), OLD).andExpect(status().isAccepted());
    }

    @Test void staffAndAdminCannotUseTheseEndpoints() throws Exception {
        for (Role role : List.of(Role.STAFF, Role.ADMIN)) {
            User user = createUser(role);
            users.add(user.getId());
            Session s = new Session(tokenFor(user), null);
            changePassword(s, OLD, NEW).andExpect(status().isForbidden());
            requestEmail(s, newEmail(), OLD).andExpect(status().isForbidden());
            confirmEmail(s, newEmail(), "123456").andExpect(status().isForbidden());
        }
        assertThat(codes).isEmpty();
    }

    @Test void signedOutCallsAreRejected() throws Exception {
        postJson("/api/v1/me/password", null, Map.of("currentPassword", OLD, "newPassword", NEW))
                .andExpect(status().isUnauthorized());
    }

    private record Session(String access, String refresh) {}
    private record Mail(String to, String language, String code) {}
}
