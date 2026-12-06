package com.pfos.common.idempotency;

import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcIdempotencyStore {

    private final JdbcTemplate jdbc;

    public JdbcIdempotencyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void setLocalLockTimeout(String lockTimeout) {
        if (!lockTimeout.matches("^\\d+(ms|s|min)$")) {
            throw new IllegalArgumentException("Invalid lockTimeout: " + lockTimeout);
        }
        jdbc.execute("SET LOCAL lock_timeout = '" + lockTimeout + "'");
    }

    public boolean tryClaim(String ownerId, String idemKey, String fingerprint, Instant expiresAt) {
        int updated = jdbc.update(
                "INSERT INTO idempotency_record "
                        + "(owner_id, idem_key, fingerprint, response_status, response_body, location, expires_at) "
                        + "VALUES (?, ?, ?, 0, '{}'::jsonb, NULL, ?) "
                        + "ON CONFLICT (owner_id, idem_key) DO UPDATE "
                        + "SET fingerprint = EXCLUDED.fingerprint, "
                        + "    response_status = 0, "
                        + "    response_body = '{}'::jsonb, "
                        + "    location = NULL, "
                        + "    created_at = now(), "
                        + "    expires_at = EXCLUDED.expires_at "
                        + "WHERE idempotency_record.expires_at < now()",
                ownerId, idemKey, fingerprint, Timestamp.from(expiresAt));
        return updated == 1;
    }

    public Optional<StoredRecord> find(String ownerId, String idemKey) {
        List<StoredRecord> rows = jdbc.query(
                "SELECT fingerprint, response_status, response_body::text AS response_body, location "
                        + "FROM idempotency_record WHERE owner_id = ? AND idem_key = ?",
                (rs, i) -> new StoredRecord(
                        rs.getString("fingerprint"),
                        rs.getInt("response_status"),
                        rs.getString("response_body"),
                        rs.getString("location")),
                ownerId, idemKey);
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public void complete(String ownerId, String idemKey, int status, String responseBodyJson, String location) {
        jdbc.update(
                "UPDATE idempotency_record SET response_status = ?, response_body = ?::jsonb, location = ? "
                        + "WHERE owner_id = ? AND idem_key = ? AND response_status = 0",
                status, responseBodyJson, location, ownerId, idemKey);
    }

    public int deleteExpiredBatch(Instant now, int batchSize) {
        return jdbc.update(
                "DELETE FROM idempotency_record WHERE (owner_id, idem_key) IN ("
                        + "SELECT owner_id, idem_key FROM idempotency_record WHERE expires_at < ? LIMIT ?)",
                Timestamp.from(now), batchSize);
    }

    public static boolean isLockTimeout(DataAccessException ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof SQLException sqlEx && "55P03".equals(sqlEx.getSQLState())) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    public record StoredRecord(String fingerprint, int responseStatus, String responseBodyJson, String location) {
    }
}
