package com.ecom.provision.multitenancy;

import com.ecom.provision.context.TenantContextHolder;
import org.hibernate.context.spi.CurrentTenantIdentifierResolver;

/** Resolves the Hibernate tenant identifier (the schema name) from the current request's tenant. */
public class TenantResolver implements CurrentTenantIdentifierResolver<String> {

    @Override
    public String resolveCurrentTenantIdentifier() {
        String tenantId = TenantContextHolder.getTenant();
        return tenantId != null ? TenantSchemas.schemaFor(tenantId) : TenantSchemas.DEFAULT_SCHEMA;
    }

    @Override
    public boolean validateExistingCurrentSessions() {
        return true;
    }
}
