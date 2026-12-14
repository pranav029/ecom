package com.ecom.provision.config;

import com.ecom.core.constants.KafkaTopics;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import com.ecom.core.events.provisioning.TenantProvisioningEvent;
import com.ecom.core.messaging.KafkaClientFactory;
import com.ecom.provision.context.TenantContextFilter;
import com.ecom.provision.controllers.ProvisionController;
import com.ecom.provision.exception.ProvisionExceptionHandler;
import com.ecom.provision.messaging.ProvisioningStatusPublisher;
import com.ecom.provision.messaging.TenantProvisioningListener;
import com.ecom.provision.migration.TenantMigrationRunner;
import com.ecom.provision.multitenancy.MultiTenantProvider;
import com.ecom.provision.multitenancy.TenantResolver;
import com.ecom.provision.service.ProvisionService;
import org.apache.kafka.clients.admin.NewTopic;
import org.hibernate.cfg.MultiTenancySettings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.Assert;

import javax.sql.DataSource;

/**
 * Auto-configuration of the {@code provision} library for tenant-aware services
 * (product, inventory, order). See {@link ProvisionProperties} for the switches.
 */
@AutoConfiguration
@EnableConfigurationProperties(ProvisionProperties.class)
public class ProvisionAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ProvisionService provisionService(JdbcTemplate jdbcTemplate, DataSource dataSource, ProvisionProperties properties) {
        return new ProvisionService(jdbcTemplate, dataSource, properties);
    }

    @Bean
    @ConditionalOnProperty(name = "provision.migrations.migrate-on-startup", havingValue = "true", matchIfMissing = true)
    public TenantMigrationRunner tenantMigrationRunner(ProvisionService provisionService) {
        return new TenantMigrationRunner(provisionService);
    }

    /** Schema-per-tenant routing, applied through Boot's own JPA setup so its JPA properties still apply. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "provision.multitenancy.enabled", havingValue = "true")
    static class MultiTenancyConfiguration {

        @Bean
        public MultiTenantProvider multiTenantProvider(DataSource dataSource) {
            return new MultiTenantProvider(dataSource);
        }

        @Bean
        public TenantResolver tenantResolver() {
            return new TenantResolver();
        }

        @Bean
        public HibernatePropertiesCustomizer multiTenancyHibernatePropertiesCustomizer(
                MultiTenantProvider connectionProvider, TenantResolver tenantResolver) {
            return hibernateProperties -> {
                hibernateProperties.put(MultiTenancySettings.MULTI_TENANT_CONNECTION_PROVIDER, connectionProvider);
                hibernateProperties.put(MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, tenantResolver);
            };
        }

        @Bean
        public FilterRegistrationBean<TenantContextFilter> tenantContextFilter() {
            FilterRegistrationBean<TenantContextFilter> registration = new FilterRegistrationBean<>(new TenantContextFilter());
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
            return registration;
        }
    }

    /** The service's part in the provisioning saga. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "provision.events.enabled", havingValue = "true", matchIfMissing = true)
    static class ProvisioningMessagingConfiguration {

        @Bean
        @ConditionalOnMissingBean
        public KafkaClientFactory kafkaClientFactory(KafkaProperties kafkaProperties) {
            return new KafkaClientFactory(kafkaProperties);
        }

        @Bean(TenantProvisioningListener.CONTAINER_FACTORY)
        public ConcurrentKafkaListenerContainerFactory<String, TenantProvisioningEvent> tenantProvisioningListenerContainerFactory(
                KafkaClientFactory kafkaClientFactory) {
            return kafkaClientFactory.jsonListenerContainerFactory(TenantProvisioningEvent.class);
        }

        @Bean
        public ProvisioningStatusPublisher provisioningStatusPublisher(KafkaClientFactory kafkaClientFactory) {
            return new ProvisioningStatusPublisher(kafkaClientFactory.<ServiceProvisioningStatusEvent>jsonTemplate());
        }

        @Bean
        public TenantProvisioningListener tenantProvisioningListener(
                ProvisionService provisionService, ProvisioningStatusPublisher publisher, ProvisionProperties properties,
                @Value("${spring.application.name}") String applicationName) {
            Assert.notNull(properties.getService(),
                    "provision.service must be set (PRODUCT, INVENTORY or ORDER) when provision.events.enabled is true");
            return new TenantProvisioningListener(provisionService, publisher, properties.getService(), applicationName);
        }

        @Bean
        public NewTopic tenantProvisioningTopic(ProvisionProperties properties) {
            return topic(KafkaTopics.TENANT_PROVISIONING, properties);
        }

        @Bean
        public NewTopic tenantProvisioningStatusTopic(ProvisionProperties properties) {
            return topic(KafkaTopics.TENANT_PROVISIONING_STATUS, properties);
        }

        @Bean
        public NewTopic tenantProvisioningDeadLetterTopic(ProvisionProperties properties) {
            return topic(KafkaTopics.deadLetterTopic(KafkaTopics.TENANT_PROVISIONING), properties);
        }

        private static NewTopic topic(String name, ProvisionProperties properties) {
            return TopicBuilder.name(name)
                    .partitions(properties.getTopics().getPartitions())
                    .replicas(properties.getTopics().getReplicas())
                    .build();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "provision.api.enabled", havingValue = "true")
    static class ProvisionApiConfiguration {

        @Bean
        public ProvisionController provisionController(ProvisionService provisionService) {
            return new ProvisionController(provisionService);
        }

        @Bean
        public ProvisionExceptionHandler provisionExceptionHandler() {
            return new ProvisionExceptionHandler();
        }
    }
}
