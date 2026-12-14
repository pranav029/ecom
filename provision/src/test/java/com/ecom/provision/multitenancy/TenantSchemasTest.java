package com.ecom.provision.multitenancy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TenantSchemasTest {

    @Test
    void mapsUuidTenantIdToSchema() {
        assertThat(TenantSchemas.schemaFor("3F2C9A52-1d4e-4b7a-9c0e-5a1b2c3d4e5f"))
                .isEqualTo("tenant_3f2c9a52_1d4e_4b7a_9c0e_5a1b2c3d4e5f");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "a; DROP SCHEMA public", "x\"y", "a b", "-leading", "tenant/../x",
            "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void rejectsUnsafeTenantIds(String tenantId) {
        assertThat(TenantSchemas.isValidTenantId(tenantId)).isFalse();
        assertThatThrownBy(() -> TenantSchemas.schemaFor(tenantId)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsNullTenantId() {
        assertThat(TenantSchemas.isValidTenantId(null)).isFalse();
    }

    @Test
    void schemaNameFitsPostgresIdentifierLimit() {
        String longest = "a".repeat(56);
        assertThat(TenantSchemas.schemaFor(longest)).hasSizeLessThanOrEqualTo(63);
    }

    @Test
    void quotesOnlySafeSchemaNames() {
        assertThat(TenantSchemas.quote("tenant_abc")).isEqualTo("\"tenant_abc\"");
        assertThatThrownBy(() -> TenantSchemas.quote("tenant_abc\"; DROP")).isInstanceOf(IllegalArgumentException.class);
    }
}
