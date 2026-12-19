package org.radud;

import org.radud.db.DatabaseDemo;
import org.radud.db.OracleDemo;
import org.radud.db.PostgresDemo;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Map;

public class Main {

    record Customer(String fullName, String email, BigDecimal balance) {
    }

    static final List<Customer> SAMPLE_DATA = List.of(
            new Customer("andrei popescu", "andrei.popescu@example.org", new BigDecimal("1815.12")),
            new Customer("maria ionescu", "maria.ionescu@example.org", new BigDecimal("1912.06")),
            new Customer("elena popa", "elena.popa@example.org", new BigDecimal("1906.12")),
            new Customer("mihai stan", "mihai.stan@example.org", new BigDecimal("1994.00")),
            new Customer("ioana dumitru", "ioana.dumitru@example.org", new BigDecimal("1996.00")));

    private static final int CONNECT_ATTEMPTS = Integer.parseInt(env("CONNECT_ATTEMPTS", "60"));
    private static final Duration RETRY_DELAY = Duration.ofSeconds(5);

    public static void main(String[] args) {
        System.out.println("=== Post-quantum TLS database demo ===");
        System.out.println("Java runtime          : " + Runtime.version());
        System.out.println("Client TLS groups     : "
                + System.getProperty("jdk.tls.namedGroups", "(JDK default; X25519MLKEM768 first on JDK 27+)"));
        System.out.println("Client TLS protocols  : " + System.getProperty("jdk.tls.client.protocols", "(JDK default)"));
        System.out.println();

        List<DatabaseDemo> targets = List.of(
                new PostgresDemo(
                        env("PG_HOST", "postgres"), Integer.parseInt(env("PG_PORT", "5432")),
                        env("PG_DATABASE", "pqdemo"), env("PG_USER", "pqdemo"), env("PG_PASSWORD", "pqdemo"),
                        env("PG_CA_CERT", "/certs/postgres/ca.crt")),
                new OracleDemo(
                        env("ORACLE_HOST", "oracle"), Integer.parseInt(env("ORACLE_PORT", "2484")),
                        env("ORACLE_SERVICE", "FREEPDB1"), env("ORACLE_USER", "pqdemo"),
                        env("ORACLE_PASSWORD", "pqdemo"), env("ORACLE_SERVER_CERT", "/certs/oracle/server.crt")));

        boolean allOk = true;
        for (DatabaseDemo target : targets) {
            allOk &= runDemo(target);
        }

        System.out.println(allOk ? "=== All databases: OK ===" : "=== One or more databases FAILED ===");
        System.exit(allOk ? 0 : 1);
    }

    private static boolean runDemo(DatabaseDemo db) {
        System.out.println("--- " + db.name() + " @ " + db.endpoint() + " ---");
        try (Connection conn = connectWithRetry(db)) {
            System.out.println("Connected. TLS session:");
            for (Map.Entry<String, String> e : db.tlsDetails(conn).entrySet()) {
                System.out.printf("  %-32s %s%n", e.getKey(), e.getValue());
            }

            writeSampleData(db, conn);
            readSampleData(conn);
            System.out.println();
            return true;
        } catch (Exception e) {
            System.out.println("FAILED: " + e);
            Throwable cause = e.getCause();
            while (cause != null) {
                System.out.println("  caused by: " + cause);
                cause = cause.getCause();
            }
            System.out.println();
            return false;
        }
    }

    private static Connection connectWithRetry(DatabaseDemo db) throws SQLException, InterruptedException {
        SQLException last = null;
        for (int attempt = 1; attempt <= CONNECT_ATTEMPTS; attempt++) {
            try {
                return db.connect();
            } catch (SQLException e) {
                last = e;
                System.out.printf("  attempt %d/%d: %s%n", attempt, CONNECT_ATTEMPTS, e.getMessage().lines().findFirst().orElse(""));
                Thread.sleep(RETRY_DELAY);
            }
        }
        throw last;
    }

    private static void writeSampleData(DatabaseDemo db, Connection conn) throws SQLException {
        conn.setAutoCommit(false);
        try (Statement st = conn.createStatement()) {
            st.execute("DROP TABLE IF EXISTS pq_demo_customer");
            st.execute(db.createTableSql());
        }
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO pq_demo_customer (full_name, email, balance) VALUES (?, ?, ?)")) {
            for (Customer c : SAMPLE_DATA) {
                ps.setString(1, c.fullName());
                ps.setString(2, c.email());
                ps.setBigDecimal(3, c.balance());
                ps.addBatch();
            }
            ps.executeBatch();
        }
        conn.commit();
        System.out.println("Wrote " + SAMPLE_DATA.size() + " rows to pq_demo_customer");
    }

    private static void readSampleData(Connection conn) throws SQLException {
        System.out.println("Read back:");
        System.out.printf("  %-4s %-15s %-27s %10s%n", "ID", "NAME", "EMAIL", "BALANCE");
        int rows = 0;
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id, full_name, email, balance FROM pq_demo_customer ORDER BY id")) {
            while (rs.next()) {
                rows++;
                System.out.printf("  %-4d %-15s %-27s %10s%n", rs.getLong("id"), rs.getString("full_name"),
                        rs.getString("email"),
                        rs.getBigDecimal("balance").setScale(2, java.math.RoundingMode.UNNECESSARY));
            }
        }
        if (rows != SAMPLE_DATA.size()) {
            throw new SQLException("Expected " + SAMPLE_DATA.size() + " rows but read " + rows);
        }
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
