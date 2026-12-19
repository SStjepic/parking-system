package rs.ac.uns.sep.team15.psp.merchant;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;

import com.zaxxer.hikari.HikariDataSource;

import static org.assertj.core.api.Assertions.assertThat;

class LegacyMerchantMigrationTests {

    @Test
    void linksExistingMerchantUsersToBackfilledMerchantRecords() throws SQLException {
        String databaseName = "legacy_merchant_" + UUID.randomUUID().toString().replace("-", "");
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setJdbcUrl("jdbc:h2:mem:" + databaseName + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1");
        dataSource.setUsername("sa");
        dataSource.setPassword("");
        UUID adminId = UUID.randomUUID();
        UUID merchantUserId = UUID.randomUUID();
        Instant createdAt = Instant.parse("2026-01-01T10:00:00Z");
        try (dataSource; Connection connection = dataSource.getConnection()) {
            Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                    .target(MigrationVersion.fromVersion("5")).load().migrate();
            insertUser(connection, adminId, "admin@example.com", "SUPER_ADMIN", createdAt);
            insertUser(connection, merchantUserId, "legacy@example.com", "MERCHANT", createdAt.plusSeconds(60));
            Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
                    .target(MigrationVersion.fromVersion("6")).load().migrate();

            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT id, name, contact_email, created_by FROM merchants WHERE id = ?")) {
                statement.setObject(1, merchantUserId);
                try (ResultSet result = statement.executeQuery()) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getObject("id", UUID.class)).isEqualTo(merchantUserId);
                    assertThat(result.getString("name")).isEqualTo("legacy@example.com");
                    assertThat(result.getString("contact_email")).isEqualTo("legacy@example.com");
                    assertThat(result.getObject("created_by", UUID.class)).isEqualTo(adminId);
                }
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT merchant_id FROM psp_users WHERE id = ?")) {
                statement.setObject(1, merchantUserId);
                try (ResultSet result = statement.executeQuery()) {
                    assertThat(result.next()).isTrue();
                    assertThat(result.getObject("merchant_id", UUID.class)).isEqualTo(merchantUserId);
                }
            }
        }
    }

    private static void insertUser(Connection connection, UUID id, String email,
                                   String role, Instant createdAt) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO psp_users
                    (id, email, password_hash, role, failed_login_attempts, locked_until, created_at)
                VALUES (?, ?, 'unused', ?, 0, NULL, ?)
                """)) {
            statement.setObject(1, id);
            statement.setString(2, email);
            statement.setString(3, role);
            statement.setObject(4, createdAt);
            statement.executeUpdate();
        }
    }
}