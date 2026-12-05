package rs.ac.uns.sep.team15.parkingsystem.support;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Puts sessions and orders into states that F4 has no code for yet (activation, payment), straight in the DB.
 * Respects the schema's CHECKs.
 */
public final class TestSessions {

    private TestSessions() {
    }

    public static void insertSession(JdbcTemplate jdbc, UUID userId, UUID vehicleId, UUID zoneId, String status,
                                     Instant start, Instant end) {
        jdbc.update("insert into parking_sessions (id, user_id, vehicle_id, zone_id, status, start_time, end_time,"
                        + " version, created_at) values (?, ?, ?, ?, ?, ?, ?, 0, ?)",
                UUID.randomUUID(), userId, vehicleId, zoneId, status, utc(start), utc(end), utc(Instant.EPOCH));
    }

    public static void setOrderStatus(JdbcTemplate jdbc, UUID merchantOrderId, String status) {
        jdbc.update("update parking_orders set status = ? where merchant_order_id = ?", status, merchantOrderId);
    }

    public static void activateSession(JdbcTemplate jdbc, UUID sessionId, Instant start, Instant end) {
        jdbc.update("update parking_sessions set status = 'ACTIVE', start_time = ?, end_time = ? where id = ?",
                utc(start), utc(end), sessionId);
    }

    public static void cancelSession(JdbcTemplate jdbc, UUID sessionId) {
        jdbc.update("update parking_sessions set status = 'CANCELLED' where id = ?", sessionId);
    }

    /** Checkout requests commit, so tests that make them clean up afterwards. */
    public static void deleteAll(JdbcTemplate jdbc) {
        jdbc.update("delete from status_history");
        jdbc.update("delete from parking_orders");
        jdbc.update("delete from parking_sessions");
    }

    private static Object utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
