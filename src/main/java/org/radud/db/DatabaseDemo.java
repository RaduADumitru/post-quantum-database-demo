package org.radud.db;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

public interface DatabaseDemo {

    String name();

    String endpoint();

    Connection connect() throws SQLException;

    Map<String, String> tlsDetails(Connection connection) throws SQLException;

    String createTableSql();
}
