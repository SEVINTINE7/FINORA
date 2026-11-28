package lk.finora.api.db;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.context.ActiveProfiles;

/**
 * T72 (D74): V26 deletes STAFF still waiting for activation, keeps every other account and drops staff_activations.
 * Runs the real V26 script against a re-created V16 table. Not transactional: MySQL DDL commits, so the test
 * removes its own rows.
 */
@SpringBootTest
@ActiveProfiles("test")
class StaffActivationRetirementMigrationTest {
    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private javax.sql.DataSource dataSource;

    @Test
    void v26DeletesOnlyPendingStaffAndDropsTheActivationTable() {
        assertThat(tableExists()).isFalse();
        String run = UUID.randomUUID().toString().substring(0, 8);
        long pending = user("pending-" + run + "@example.test", "STAFF", "DISABLED");
        long activeStaff = user("staff-" + run + "@example.test", "STAFF", "ACTIVE");
        long disabledStaff = user("disabled-" + run + "@example.test", "STAFF", "DISABLED");
        long ordinary = user("user-" + run + "@example.test", "USER", "ACTIVE");
        try {
            jdbc.execute("""
                    CREATE TABLE staff_activations (
                        staff_id BIGINT PRIMARY KEY,
                        password_hash VARCHAR(100) NOT NULL,
                        expires_at DATETIME(6) NOT NULL,
                        CONSTRAINT fk_staff_activation_user FOREIGN KEY (staff_id) REFERENCES users (id) ON DELETE CASCADE
                    )""");
            jdbc.update("INSERT INTO staff_activations VALUES (?, 'x', UTC_TIMESTAMP(6) + INTERVAL 1 DAY)", pending);

            new ResourceDatabasePopulator(new ClassPathResource("db/migration/V26__retire_staff_activation.sql"))
                    .execute(dataSource);

            assertThat(tableExists()).isFalse();
            assertThat(count(pending)).isZero();
            assertThat(count(activeStaff)).isOne();
            assertThat(count(disabledStaff)).isOne();
            assertThat(count(ordinary)).isOne();
        } finally {
            jdbc.execute("DROP TABLE IF EXISTS staff_activations");
            for (long id : new long[]{pending, activeStaff, disabledStaff, ordinary}) {
                jdbc.update("DELETE FROM users WHERE id = ?", id);
            }
        }
    }

    private long user(String email, String role, String status) {
        jdbc.update("INSERT INTO users (email, password_hash, full_name, role, status) VALUES (?, 'x', 'Synthetic', ?, ?)",
                email, role, status);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private int count(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, id);
    }

    private boolean tableExists() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM information_schema.tables
                WHERE table_schema = DATABASE() AND table_name = 'staff_activations'
                """, Integer.class) > 0;
    }
}
