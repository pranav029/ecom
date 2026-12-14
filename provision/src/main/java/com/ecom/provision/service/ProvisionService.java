package com.ecom.provision.service;

import com.ecom.provision.config.ProvisionProperties;
import com.ecom.provision.exception.TenantProvisioningException;
import com.ecom.provision.multitenancy.TenantSchemas;
import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.List;

/**
 * Creates, migrates and drops tenant schemas.
 * <p>
 * Every operation is idempotent, because Kafka delivers at least once and the same request can arrive twice:
 * provisioning an existing schema only applies pending migrations, and dropping a missing schema does nothing.
 */
@Slf4j
public class ProvisionService {
    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final ProvisionProperties properties;

    public ProvisionService(JdbcTemplate jdbcTemplate, DataSource dataSource, ProvisionProperties properties) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.properties = properties;
    }

    public void provisionTenant(String tenantId) {
        final String schema = TenantSchemas.schemaFor(tenantId);
        final boolean existedBefore = schemaExists(schema);

        try {
            log.info("Provisioning tenant {} (schema {}, already existed: {})", tenantId, schema, existedBefore);
            jdbcTemplate.execute("CREATE SCHEMA IF NOT EXISTS " + TenantSchemas.quote(schema));
            migrateSchema(schema);
            log.info("Tenant {} provisioned", tenantId);
        } catch (RuntimeException e) {
            log.error("Provisioning of tenant {} failed", tenantId, e);
            // Clean up only what this attempt created. A schema that existed before may hold tenant data.
            if (!existedBefore) {
                try {
                    dropSchema(schema);
                } catch (RuntimeException dropFailure) {
                    log.error("Could not drop schema {} after failed provisioning", schema, dropFailure);
                    e.addSuppressed(dropFailure);
                }
            }
            throw new TenantProvisioningException("Failed to provision tenant " + tenantId + ": " + rootCauseMessage(e), e);
        }
    }

    public void deprovisionTenant(String tenantId) {
        final String schema = TenantSchemas.schemaFor(tenantId);
        try {
            log.warn("Deprovisioning tenant {}: dropping schema {}", tenantId, schema);
            dropSchema(schema);
        } catch (RuntimeException e) {
            throw new TenantProvisioningException("Failed to deprovision tenant " + tenantId + ": " + rootCauseMessage(e), e);
        }
    }

    /** Applies any pending migrations to every existing tenant schema. */
    public void migrateAllTenants() {
        List<String> schemas = findTenantSchemas();
        log.info("Migrating {} tenant schema(s)", schemas.size());
        for (String schema : schemas) {
            try {
                migrateSchema(schema);
            } catch (RuntimeException e) {
                // One broken tenant must not keep the service, and every other tenant, from starting.
                log.error("Migration of tenant schema {} failed", schema, e);
            }
        }
    }

    public List<String> findTenantSchemas() {
        return jdbcTemplate.queryForList(
                "SELECT schema_name FROM information_schema.schemata WHERE schema_name LIKE ? ESCAPE '!' ORDER BY schema_name",
                String.class, TenantSchemas.PREFIX.replace("_", "!_") + "%");
    }

    private void migrateSchema(String schema) {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .defaultSchema(schema)
                .createSchemas(false)
                .locations(properties.getMigrations().getLocation())
                // A non-empty schema without Flyway history is unexpected: fail rather than skip V1.
                .baselineOnMigrate(false)
                .validateOnMigrate(true)
                .cleanDisabled(true)
                .load()
                .migrate();
    }

    private boolean schemaExists(String schema) {
        Boolean exists = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM information_schema.schemata WHERE schema_name = ?)", Boolean.class, schema);
        return Boolean.TRUE.equals(exists);
    }

    private void dropSchema(String schema) {
        jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + TenantSchemas.quote(schema) + " CASCADE");
    }

    private static String rootCauseMessage(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() != null ? root.getMessage() : root.getClass().getSimpleName();
    }
}
