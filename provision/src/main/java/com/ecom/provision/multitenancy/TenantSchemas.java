package com.ecom.provision.multitenancy;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The single place that maps a tenant to its database schema.
 * <p>
 * The schema comes from the immutable tenant id (a UUID), not from the company code,
 * because the company code can be edited and the schema must never move.
 * The tenant id is validated against a strict whitelist before it is used, since it ends up in DDL
 * and in {@code SET search_path}, where JDBC bind parameters are not allowed.
 */
public final class TenantSchemas {

    public static final String PREFIX = "tenant_";
    public static final String DEFAULT_SCHEMA = "public";

    /** PostgreSQL identifiers are limited to 63 bytes; the prefix uses 7 of them. */
    private static final Pattern TENANT_ID = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,55}$");
    private static final Pattern SCHEMA_NAME = Pattern.compile("^[a-z_][a-z0-9_]{0,62}$");

    private TenantSchemas() {
    }

    public static boolean isValidTenantId(String tenantId) {
        return tenantId != null && TENANT_ID.matcher(tenantId).matches();
    }

    /** {@code 6f1c...-...} becomes {@code tenant_6f1c..._...}. */
    public static String schemaFor(String tenantId) {
        if (!isValidTenantId(tenantId)) {
            throw new IllegalArgumentException("Invalid tenant id: " + tenantId);
        }
        return PREFIX + tenantId.toLowerCase(Locale.ROOT).replace('-', '_');
    }

    /** Returns the schema name as a quoted SQL identifier, after checking that it is safe. */
    public static String quote(String schemaName) {
        if (schemaName == null || !SCHEMA_NAME.matcher(schemaName).matches()) {
            throw new IllegalArgumentException("Invalid schema name: " + schemaName);
        }
        return '"' + schemaName + '"';
    }
}
