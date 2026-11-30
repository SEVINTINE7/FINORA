package lk.finora.api.security;

import java.sql.DriverManager;
import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against the dedicated MySQL fixture with an IP-only certificate and a separate wrong CA. */
@EnabledIfEnvironmentVariable(named = "FINORA_TEST_TLS_WRONG_CA", matches = ".+")
class JdbcTlsVerificationTest {
    @Test
    void verifiesCertificateAndHostnameAndRejectsPlaintext() throws Exception {
        String url = System.getenv("TEST_DB_URL");
        assertThat(url).startsWith("jdbc:mariadb://127.0.0.1:");
        assertThat(url).contains("/finora_test?sslMode=verify-full&serverSslCert=");
        String user = System.getenv("TEST_DB_USER");
        String password = System.getenv("TEST_DB_PASS");
        try (var connection = DriverManager.getConnection(url, user, password);
             var statement = connection.createStatement();
             var result = statement.executeQuery("SHOW SESSION STATUS LIKE 'Ssl_cipher'")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString(2)).isNotBlank();
        }
        String wrongCa = url.replaceFirst("serverSslCert=[^&]+",
                "serverSslCert=" + System.getenv("FINORA_TEST_TLS_WRONG_CA").replace('\\', '/'));
        assertThatThrownBy(() -> DriverManager.getConnection(wrongCa, user, password))
                .isInstanceOf(SQLException.class).hasMessageContaining("PKIX");
        assertThatThrownBy(() -> DriverManager.getConnection(url.replace("127.0.0.1", "localhost"), user, password))
                .isInstanceOf(SQLException.class).hasMessageContaining("hostname verification failed");
        String plaintext = url.substring(0, url.indexOf('?')) + "?sslMode=disable";
        assertThatThrownBy(() -> DriverManager.getConnection(plaintext, user, password))
                .isInstanceOf(SQLException.class).hasMessageContaining("insecure transport");
    }
}
