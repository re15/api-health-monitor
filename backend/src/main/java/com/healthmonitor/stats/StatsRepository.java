package com.healthmonitor.stats;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Aggregations done in PostgreSQL (FILTER, percentile_cont, date_bin) rather than in Java. */
@Repository
public class StatsRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public StatsRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Summary(long total, long successful, Double avgLatencyMs, Double p95LatencyMs) {
        public Double uptimePercent() {
            return total == 0 ? null : Math.round(successful * 10000.0 / total) / 100.0;
        }
    }

    public record SeriesPoint(Instant bucket, long total, long successful, Double avgLatencyMs, Integer maxLatencyMs) {
    }

    public record RecentCheck(boolean success, Integer latencyMs, Instant checkedAt) {
    }

    public record DayStat(LocalDate day, long total, long successful) {
    }

    public Map<Long, Summary> summaries(Collection<Long> monitorIds, Instant since) {
        Map<Long, Summary> out = new HashMap<>();
        if (monitorIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                SELECT monitor_id,
                       count(*)                                   AS total,
                       count(*) FILTER (WHERE success)            AS ok,
                       (avg(latency_ms) FILTER (WHERE success))::float8 AS avg_latency,
                       percentile_cont(0.95) WITHIN GROUP (ORDER BY latency_ms) FILTER (WHERE success) AS p95
                  FROM check_results
                 WHERE monitor_id IN (:ids) AND checked_at >= :since
                 GROUP BY monitor_id
                """, params(monitorIds, since), rs -> {
            out.put(rs.getLong("monitor_id"), new Summary(rs.getLong("total"), rs.getLong("ok"),
                    (Double) rs.getObject("avg_latency", Double.class), (Double) rs.getObject("p95", Double.class)));
        });
        return out;
    }

    public List<SeriesPoint> series(Long monitorId, Instant since, String bucket) {
        MapSqlParameterSource p = new MapSqlParameterSource("id", monitorId)
                .addValue("since", Timestamp.from(since))
                .addValue("bucket", bucket);
        return jdbc.query("""
                SELECT date_bin(CAST(:bucket AS interval), checked_at, TIMESTAMPTZ '2000-01-01 00:00:00+00') AS bucket,
                       count(*)                               AS total,
                       count(*) FILTER (WHERE success)        AS ok,
                       (avg(latency_ms) FILTER (WHERE success))::float8 AS avg_latency,
                       max(latency_ms) FILTER (WHERE success) AS max_latency
                  FROM check_results
                 WHERE monitor_id = :id AND checked_at >= :since
                 GROUP BY 1
                 ORDER BY 1
                """, p, (rs, i) -> new SeriesPoint(rs.getTimestamp("bucket").toInstant(), rs.getLong("total"),
                rs.getLong("ok"), (Double) rs.getObject("avg_latency", Double.class),
                (Integer) rs.getObject("max_latency", Integer.class)));
    }

    /** The last {@code limit} checks per monitor, oldest first, for sparklines. */
    public Map<Long, List<RecentCheck>> recent(Collection<Long> monitorIds, Instant since, int limit) {
        Map<Long, List<RecentCheck>> out = new HashMap<>();
        if (monitorIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                SELECT monitor_id, success, latency_ms, checked_at FROM (
                    SELECT monitor_id, success, latency_ms, checked_at,
                           row_number() OVER (PARTITION BY monitor_id ORDER BY checked_at DESC) AS rn
                      FROM check_results
                     WHERE monitor_id IN (:ids) AND checked_at >= :since) t
                 WHERE rn <= :limit
                 ORDER BY monitor_id, checked_at
                """, params(monitorIds, since).addValue("limit", limit), rs -> {
            out.computeIfAbsent(rs.getLong("monitor_id"), k -> new ArrayList<>())
                    .add(new RecentCheck(rs.getBoolean("success"), (Integer) rs.getObject("latency_ms", Integer.class),
                            rs.getTimestamp("checked_at").toInstant()));
        });
        return out;
    }

    /** Per-day (UTC) totals for the status page bars. */
    public Map<Long, List<DayStat>> daily(Collection<Long> monitorIds, Instant since) {
        Map<Long, List<DayStat>> out = new HashMap<>();
        if (monitorIds.isEmpty()) {
            return out;
        }
        jdbc.query("""
                SELECT monitor_id, (checked_at AT TIME ZONE 'UTC')::date AS day,
                       count(*) AS total, count(*) FILTER (WHERE success) AS ok
                  FROM check_results
                 WHERE monitor_id IN (:ids) AND checked_at >= :since
                 GROUP BY 1, 2
                 ORDER BY 1, 2
                """, params(monitorIds, since), rs -> {
            out.computeIfAbsent(rs.getLong("monitor_id"), k -> new ArrayList<>())
                    .add(new DayStat(rs.getDate("day").toLocalDate(), rs.getLong("total"), rs.getLong("ok")));
        });
        return out;
    }

    private static MapSqlParameterSource params(Collection<Long> ids, Instant since) {
        return new MapSqlParameterSource("ids", ids).addValue("since", Timestamp.from(since));
    }
}
