package org.radud.db;

import org.radud.tls.PqPgSslSocketFactory;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

public class PostgresDemo implements DatabaseDemo {

    private final String host;
    private final int port;
    private final String database;
    private final String user;
    private final String password;
    private final String caCertPath;

    public PostgresDemo(String host, int port, String database, String user, String password, String caCertPath) {
        this.host = host;
        this.port = port;
        this.database = database;
        this.user = user;
        this.password = password;
        this.caCertPath = caCertPath;
    }

    @Override
    public String name() {
        return "PostgreSQL";
    }

    @Override
    public String endpoint() {
        return "jdbc:postgresql://" + host + ":" + port + "/" + database;
    }

    @Override
    public Connection connect() throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", user);
        props.setProperty("password", password);
        props.setProperty("ssl", "true");
        props.setProperty("sslmode", "verify-full");          // TLS required + CA and hostname checks
        props.setProperty("sslrootcert", caCertPath);
        props.setProperty("sslfactory", PqPgSslSocketFactory.class.getName());
        props.setProperty("ApplicationName", "pq-db-demo");
        return DriverManager.getConnection(endpoint(), props);
    }

    @Override
    public Map<String, String> tlsDetails(Connection connection) throws SQLException {
        Map<String, String> details = new LinkedHashMap<>();
        details.put("client handshake", PqPgSslSocketFactory.lastHandshake());
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT ssl, version, cipher, bits, current_setting('ssl_groups') AS groups, "
                             + "current_setting('ssl_min_protocol_version') AS min_proto "
                             + "FROM pg_stat_ssl WHERE pid = pg_backend_pid()")) {
            if (rs.next()) {
                details.put("server pg_stat_ssl", "ssl=" + rs.getBoolean("ssl") + ", " + rs.getString("version")
                        + ", " + rs.getString("cipher") + " (" + rs.getInt("bits") + " bits)");
                details.put("server ssl_groups", rs.getString("groups"));
                details.put("server ssl_min_protocol_version", rs.getString("min_proto"));
            }
        }
        return details;
    }

    @Override
    public String createTableSql() {
        return """
                CREATE TABLE IF NOT EXISTS pq_demo_customer (
                    id          INTEGER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    full_name   VARCHAR(100)   NOT NULL,
                    email       VARCHAR(200)   NOT NULL,
                    balance     NUMERIC(12, 2) NOT NULL,
                    created_at  TIMESTAMP      DEFAULT CURRENT_TIMESTAMP NOT NULL
                )""";
    }
}
