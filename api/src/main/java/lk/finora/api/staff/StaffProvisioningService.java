package lk.finora.api.staff;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import lk.finora.api.common.error.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * T72 (D66, D74): STAFF accounts are created ACTIVE with a password the ADMIN sets, exactly like ADMIN accounts
 * (T59). Only the BCrypt hash is stored; the password is never returned or logged.
 */
@Service
class StaffProvisioningService {
    private static final RowMapper<Staff> STAFF = (row, n) -> new Staff(row.getLong("id"), row.getString("email"),
            row.getString("full_name"), row.getString("status"));
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    StaffProvisioningService(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    @Transactional
    public Staff create(long actor, String email, String fullName, String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Choose a shorter password");
        }
        String normalized = email.strip().toLowerCase(Locale.ROOT);
        try {
            jdbc.update("""
                    INSERT INTO users (email, full_name, password_hash, role, status)
                    VALUES (?, ?, ?, 'STAFF', 'ACTIVE')
                    """, normalized, fullName.strip(), encoder.encode(password));
        } catch (DuplicateKeyException duplicate) {
            throw new ApiException("CONFLICT", HttpStatus.CONFLICT, "Email is already registered");
        }
        Staff created = jdbc.queryForObject("""
                SELECT id, email, full_name, status FROM users WHERE email = ? AND role = 'STAFF'
                """, STAFF, normalized);
        jdbc.update("INSERT INTO audit_events (actor_id, action, target_type, target_id) VALUES (?, ?, 'STAFF', ?)",
                actor, "STAFF_CREATED", created.id());
        return created;
    }

    @Transactional
    void setEnabled(long id, boolean enabled) {
        int changed = jdbc.update("""
                UPDATE users SET status = ?, staff_session_generation = staff_session_generation + 1
                WHERE id = ? AND role = 'STAFF' AND status <> ?
                """, enabled ? "ACTIVE" : "DISABLED", id, enabled ? "ACTIVE" : "DISABLED");
        if (changed != 1) throw ApiException.notFound("Staff account unavailable for this change");
    }

    List<Staff> list() {
        return jdbc.query("""
                SELECT id, email, full_name, status FROM users WHERE role = 'STAFF' ORDER BY id DESC LIMIT 100
                """, STAFF);
    }

    record Staff(long id, String email, String fullName, String status) {}
}
