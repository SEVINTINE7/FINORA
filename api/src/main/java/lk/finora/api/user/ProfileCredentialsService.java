package lk.finora.api.user;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import lk.finora.api.account.FinanceWriteLock;
import lk.finora.api.common.error.ApiException;
import lk.finora.api.common.error.ErrorCodes;
import lk.finora.api.user.dto.ChangeEmailRequest;
import lk.finora.api.user.dto.ChangePasswordRequest;
import lk.finora.api.user.dto.ConfirmEmailRequest;
import lk.finora.api.user.dto.MeResponse;

/**
 * T74/D78: a signed-in USER changes their password or email. Every step locks the users row first,
 * so codes, attempts and counters are serialized. ApiException does not roll back: a wrong password
 * or a failed code attempt is recorded and then the error is thrown, and nothing else is written
 * before any throw.
 */
@Service
@Transactional(isolation = Isolation.READ_COMMITTED, noRollbackFor = ApiException.class)
class ProfileCredentialsService {
    static final int MAX_WRONG_PASSWORDS = 5; // per 15 minutes, shared by /me/password and /me/email
    static final int MAX_CODES_PER_HOUR = 3;
    static final int MAX_CODE_ATTEMPTS = 5;

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final FinanceWriteLock owners;
    private final ProfileChangeMailer mailer;
    private final MeService me;
    private final SecureRandom random = new SecureRandom();

    ProfileCredentialsService(JdbcTemplate jdbc, PasswordEncoder encoder, FinanceWriteLock owners,
            ProfileChangeMailer mailer, MeService me) {
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.owners = owners;
        this.mailer = mailer;
        this.me = me;
    }

    public void changePassword(long userId, ChangePasswordRequest request) {
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Choose a shorter password");
        }
        Account account = lock(userId);
        checkPassword(account, request.currentPassword());
        if (encoder.matches(request.newPassword(), account.passwordHash())) {
            throw ApiException.badRequest("New password must be different from the current one");
        }
        jdbc.update("""
                UPDATE users SET password_hash = ?, staff_session_generation = staff_session_generation + 1
                WHERE id = ?
                """, encoder.encode(request.newPassword()), userId);
        // D72/D78: every device signs out, this one included; old access tokens stop working.
        jdbc.update("UPDATE refresh_tokens SET revoked_at = UTC_TIMESTAMP(6) WHERE user_id = ? AND revoked_at IS NULL",
                userId);
        jdbc.update("DELETE FROM consent_recovery_grants WHERE user_id = ?", userId);
        deleteCode(userId);
        audit(userId, "PASSWORD_CHANGED");
    }

    public void requestEmailChange(long userId, ChangeEmailRequest request) {
        Account account = lock(userId);
        checkPassword(account, request.password());
        String newEmail = normalize(request.newEmail());
        if (newEmail.equals(account.email())) {
            throw ApiException.badRequest("New email is the same as the current one");
        }
        if (emailTaken(newEmail, userId)) throw emailTaken();

        jdbc.update("DELETE FROM email_change_issuances WHERE user_id = ? "
                + "AND issued_at <= UTC_TIMESTAMP(6) - INTERVAL 1 HOUR", userId);
        int issued = jdbc.queryForObject("SELECT COUNT(*) FROM email_change_issuances WHERE user_id = ?",
                Integer.class, userId);
        if (issued >= MAX_CODES_PER_HOUR) throw tooMany("Too many codes requested. Try again later");

        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        deleteCode(userId);
        jdbc.update("""
                INSERT INTO email_change_codes (user_id, new_email, code_hash, expires_at, attempts, created_at)
                VALUES (?, ?, ?, UTC_TIMESTAMP(6) + INTERVAL 15 MINUTE, 0, UTC_TIMESTAMP(6))
                """, userId, newEmail, encoder.encode(code));
        jdbc.update("INSERT INTO email_change_issuances (user_id, issued_at) VALUES (?, UTC_TIMESTAMP(6))", userId);
        // Only a committed code is mailed. SMTP runs on the mailer's background executor.
        afterCommit(() -> mailer.sendCode(newEmail, account.language(), code));
    }

    public MeResponse confirmEmailChange(long userId, ConfirmEmailRequest request) {
        Account account = lock(userId);
        String newEmail = normalize(request.newEmail());
        List<Pending> rows = jdbc.query("""
                SELECT new_email, code_hash, attempts, expires_at > UTC_TIMESTAMP(6) AS unexpired
                FROM email_change_codes WHERE user_id = ?
                """, (rs, n) -> new Pending(rs.getString("new_email"), rs.getString("code_hash"),
                rs.getInt("attempts"), rs.getBoolean("unexpired")), userId);
        if (rows.isEmpty()) throw invalidCode();
        Pending pending = rows.get(0);
        if (!pending.unexpired()) {
            deleteCode(userId);
            throw invalidCode();
        }
        String code = request.code();
        boolean syntax = code != null && code.matches("[0-9]{6}");
        if (!syntax || !newEmail.equals(pending.newEmail()) || !encoder.matches(code, pending.hash())) {
            if (pending.attempts() >= MAX_CODE_ATTEMPTS - 1) {
                deleteCode(userId);
            } else {
                jdbc.update("UPDATE email_change_codes SET attempts = attempts + 1 WHERE user_id = ?", userId);
            }
            throw invalidCode();
        }
        deleteCode(userId);
        if (emailTaken(newEmail, userId)) throw emailTaken();
        try {
            jdbc.update("UPDATE users SET email = ? WHERE id = ?", newEmail, userId);
        } catch (DuplicateKeyException race) {
            throw emailTaken();
        }
        audit(userId, "EMAIL_CHANGED");
        afterCommit(() -> mailer.sendNotice(account.email(), account.language()));
        return me.getMe(userId);
    }

    /** 429 once the shared limit is reached; a wrong password is recorded, then 400 INVALID_CREDENTIALS. */
    private void checkPassword(Account account, String password) {
        jdbc.update("DELETE FROM credential_failures WHERE user_id = ? "
                + "AND failed_at <= UTC_TIMESTAMP(6) - INTERVAL 15 MINUTE", account.id());
        int failures = jdbc.queryForObject("SELECT COUNT(*) FROM credential_failures WHERE user_id = ?",
                Integer.class, account.id());
        if (failures >= MAX_WRONG_PASSWORDS) throw tooMany("Too many wrong passwords. Try again later");
        if (!encoder.matches(password, account.passwordHash())) {
            jdbc.update("INSERT INTO credential_failures (user_id, failed_at) VALUES (?, UTC_TIMESTAMP(6))",
                    account.id());
            throw new ApiException(ErrorCodes.INVALID_CREDENTIALS, HttpStatus.BAD_REQUEST, "Password is incorrect");
        }
        jdbc.update("DELETE FROM credential_failures WHERE user_id = ?", account.id());
    }

    private Account lock(long userId) {
        owners.acquire(userId); // USER role only; locks the users row (D60)
        return jdbc.queryForObject("SELECT id, email, password_hash, language FROM users WHERE id = ?",
                (rs, n) -> new Account(rs.getLong("id"), rs.getString("email"), rs.getString("password_hash"),
                        rs.getString("language")), userId);
    }

    private boolean emailTaken(String email, long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ? AND id <> ?",
                Integer.class, email, userId) > 0;
    }

    private void deleteCode(long userId) {
        jdbc.update("DELETE FROM email_change_codes WHERE user_id = ?", userId);
    }

    private void audit(long userId, String action) {
        jdbc.update("INSERT INTO audit_events (actor_id, action, target_type, target_id) VALUES (?, ?, 'USER', ?)",
                userId, action, userId);
    }

    private static void afterCommit(Runnable task) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { task.run(); }
        });
    }

    private static String normalize(String email) { return email.strip().toLowerCase(Locale.ROOT); }

    private static ApiException invalidCode() {
        return new ApiException(ErrorCodes.INVALID_EMAIL_CODE, HttpStatus.BAD_REQUEST,
                "Email code is invalid or expired");
    }

    private static ApiException emailTaken() {
        return new ApiException(ErrorCodes.EMAIL_TAKEN, HttpStatus.CONFLICT, "This email is already registered");
    }

    private static ApiException tooMany(String message) {
        return new ApiException(ErrorCodes.TOO_MANY_REQUESTS, HttpStatus.TOO_MANY_REQUESTS, message);
    }

    private record Account(long id, String email, String passwordHash, String language) {
        @Override public String toString() { return "Profile account"; }
    }

    private record Pending(String newEmail, String hash, int attempts, boolean unexpired) {
        @Override public String toString() { return "Email change metadata"; }
    }
}
