package org.radud.db;

import oracle.jdbc.pool.OracleDataSource;
import org.radud.tls.PqTls;

import javax.net.ssl.SSLContext;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

public class OracleDemo implements DatabaseDemo {

    private final String host;
    private final int port;
    private final String service;
    private final String user;
    private final String password;
    private final String serverCertPath;

    public OracleDemo(String host, int port, String service, String user, String password, String serverCertPath) {
        this.host = host;
        this.port = port;
        this.service = service;
        this.user = user;
        this.password = password;
        this.serverCertPath = serverCertPath;
    }

    @Override
    public String name() {
        return "Oracle";
    }

    @Override
    public String endpoint() {
        return "jdbc:oracle:thin:@tcps://" + host + ":" + port + "/" + service;
    }

    @Override
    public Connection connect() throws SQLException {
        SSLContext sslContext = PqTls.sslContextTrusting(Path.of(serverCertPath));

        Properties props = new Properties();
        props.setProperty("oracle.net.ssl_version", "1.3");
        props.setProperty("oracle.net.ssl_server_dn_match", "true");   // server cert must match host "oracle"
        props.setProperty("oracle.net.ssl_cipher_suites", "(TLS_AES_256_GCM_SHA384)");

        OracleDataSource ds = new OracleDataSource();
        ds.setURL(endpoint());
        ds.setUser(user);
        ds.setPassword(password);
        ds.setConnectionProperties(props);
        return ds.createConnectionBuilder().sslContext(sslContext).build();
    }

    @Override
    public Map<String, String> tlsDetails(Connection connection) throws SQLException {
        Map<String, String> details = new LinkedHashMap<>();
        try (Statement st = connection.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT SYS_CONTEXT('USERENV', 'NETWORK_PROTOCOL') AS proto, "
                             + "SYS_CONTEXT('USERENV', 'TLS_VERSION') AS tls_version, "
                             + "SYS_CONTEXT('USERENV', 'TLS_CIPHERSUITE') AS tls_cipher FROM dual")) {
            if (rs.next()) {
                details.put("server NETWORK_PROTOCOL", rs.getString("proto"));
                details.put("server TLS_VERSION", rs.getString("tls_version"));
                details.put("server TLS_CIPHERSUITE", rs.getString("tls_cipher"));
            }
        }
        return details;
    }

    @Override
    public String createTableSql() {
        return """
                CREATE TABLE IF NOT EXISTS pq_demo_customer (
                    id          NUMBER GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    full_name   VARCHAR2(100)  NOT NULL,
                    email       VARCHAR2(200)  NOT NULL,
                    balance     NUMBER(12, 2)  NOT NULL,
                    created_at  TIMESTAMP      DEFAULT CURRENT_TIMESTAMP NOT NULL
                )""";
    }
}
