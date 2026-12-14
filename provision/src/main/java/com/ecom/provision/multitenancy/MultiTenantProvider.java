package com.ecom.provision.multitenancy;

import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.jdbc.connections.spi.MultiTenantConnectionProvider;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Schema-per-tenant: points the pooled connection's {@code search_path} at the tenant schema. */
@Slf4j
public class MultiTenantProvider implements MultiTenantConnectionProvider<String> {
    private final DataSource dataSource;

    public MultiTenantProvider(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public Connection getAnyConnection() throws SQLException {
        return dataSource.getConnection();
    }

    @Override
    public void releaseAnyConnection(Connection connection) throws SQLException {
        connection.close();
    }

    @Override
    public Connection getConnection(String schemaName) throws SQLException {
        final Connection connection = getAnyConnection();
        try {
            setSearchPath(connection, schemaName);
            log.trace("search_path set to {}", schemaName);
            return connection;
        } catch (SQLException | RuntimeException e) {
            connection.close();
            throw e;
        }
    }

    @Override
    public void releaseConnection(String schemaName, Connection connection) throws SQLException {
        try {
            // Reset before the connection goes back to the pool so it cannot leak into another tenant.
            setSearchPath(connection, TenantSchemas.DEFAULT_SCHEMA);
        } catch (SQLException e) {
            log.error("Could not reset search_path after using schema {}", schemaName, e);
        } finally {
            connection.close();
        }
    }

    private static void setSearchPath(Connection connection, String schemaName) throws SQLException {
        String sql = TenantSchemas.DEFAULT_SCHEMA.equals(schemaName)
                ? "SET search_path TO public"
                : "SET search_path TO " + TenantSchemas.quote(schemaName) + ", public";
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @Override
    public boolean supportsAggressiveRelease() {
        return false;
    }

    @Override
    public boolean isUnwrappableAs(Class<?> aClass) {
        return aClass.isAssignableFrom(getClass());
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T unwrap(Class<T> aClass) {
        if (isUnwrappableAs(aClass)) {
            return (T) this;
        }
        throw new IllegalArgumentException("Unknown unwrap type: " + aClass);
    }
}
