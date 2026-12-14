package com.ecom.provision.migration;

import com.ecom.provision.service.ProvisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

/**
 * Brings every existing tenant schema up to date on startup, so a new {@code V2__...sql}
 * reaches existing tenants and not only the ones provisioned afterwards.
 */
@RequiredArgsConstructor
public class TenantMigrationRunner implements ApplicationRunner {
    private final ProvisionService provisionService;

    @Override
    public void run(ApplicationArguments args) {
        provisionService.migrateAllTenants();
    }
}
