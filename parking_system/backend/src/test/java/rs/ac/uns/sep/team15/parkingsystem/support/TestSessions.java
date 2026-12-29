package rs.ac.uns.sep.team15.parkingsystem.support;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Puts sessions and orders into states that the code under test doesn't create, straight in the DB.
 * Respects the schema's CHECKs.
 */
public final class TestSessions {

    private TestSessions() {
    }

    public static UUID insertSession(JdbcTemplate jdbc, UUID userId, UUID vehicleId, UUID zoneId, String status,
                                     Instant start, Instant end) {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into parking_sessions (id, user_id, vehicle_id, zone_id, status, start_time, end_time,"
                        + " version, created_at) values (?, ?, ?, ?, ?, ?, ?, 0, ?)",
                id, userId, vehicleId, zoneId, status, utc(start), utc(end), utc(Instant.EPOCH));
        return id;
    }

    /** A paid status gets {@code paid_at = created_at}, as the schema requires. */
    public static void setOrderStatus(JdbcTemplate jdbc, UUID merchantOrderId, String status) {
        jdbc.update("update parking_orders set status = ?, paid_at = case when ? in ('PAID', 'REFUND_PENDING',"
                + " 'REFUNDED') then created_at end where merchant_order_id = ?", status, status, merchantOrderId);
    }

    /** An order of another type than checkout creates (extension orders come with F7). Returns its merchant ID. */
    public static UUID insertOrder(JdbcTemplate jdbc, UUID sessionId, UUID userId, String type, String amount,
                                   int durationMin, Instant createdAt) {
        UUID merchantOrderId = UUID.randomUUID();
        jdbc.update("insert into parking_orders (id, session_id, user_id, type, status, duration_min, amount, currency,"
                        + " merchant_order_id, idempotency_key, version, created_at, updated_at)"
                        + " values (?, ?, ?, ?, 'CREATED', ?, ?, 'RSD', ?, ?, 0, ?, ?)",
                UUID.randomUUID(), sessionId, userId, type, durationMin, new BigDecimal(amount),
                merchantOrderId, UUID.randomUUID(), utc(createdAt), utc(createdAt));
        return merchantOrderId;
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
        jdbc.update("delete from session_reminders");
        jdbc.update("delete from webhook_events");
        jdbc.update("delete from parking_refund_requests");
        jdbc.update("delete from status_history");
        jdbc.update("delete from parking_orders");
        jdbc.update("delete from parking_sessions");
    }

    private static Object utc(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }
}
