package com.ecom.provision.config;

import com.ecom.core.events.provisioning.ServiceType;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration of the {@code provision} library, under the {@code provision.*} prefix.
 *
 * <pre>
 * provision:
 *   service: PRODUCT                 # which service this is; required to take part in tenant provisioning
 *   multitenancy.enabled: true       # route JPA to the tenant schema from the X-Tenant-ID header
 *   events.enabled: true             # consume tenant.provisioning and reply on tenant.provisioning.status
 *   migrations:
 *     location: classpath:db/migration/tenant
 *     migrate-on-startup: true       # apply new tenant migrations to every existing tenant schema
 *   api:
 *     enabled: true                  # expose POST /api/{identifier}/provision for manual provisioning
 *     identifier: product
 * </pre>
 */
@Data
@ConfigurationProperties(prefix = "provision")
public class ProvisionProperties {

    private ServiceType service;

    private Multitenancy multitenancy = new Multitenancy();
    private Events events = new Events();
    private Migrations migrations = new Migrations();
    private Api api = new Api();
    private Topics topics = new Topics();

    @Data
    public static class Multitenancy {
        private boolean enabled = false;
    }

    @Data
    public static class Events {
        private boolean enabled = true;
    }

    @Data
    public static class Migrations {
        private String location = "classpath:db/migration/tenant";
        private boolean migrateOnStartup = true;
    }

    @Data
    public static class Api {
        private boolean enabled = false;
        private String identifier = "tenant";
    }

    /** Settings for the topics this library declares. Partition count caps consumer parallelism. */
    @Data
    public static class Topics {
        private int partitions = 3;
        private short replicas = 1;
    }
}
