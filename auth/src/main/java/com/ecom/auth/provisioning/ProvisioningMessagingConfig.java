package com.ecom.auth.provisioning;

import com.ecom.core.constants.KafkaTopics;
import com.ecom.core.events.provisioning.ServiceProvisioningStatusEvent;
import com.ecom.core.messaging.KafkaClientFactory;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaAdmin;

@Configuration(proxyBeanMethods = false)
public class ProvisioningMessagingConfig {
    public static final String STATUS_CONTAINER_FACTORY = "provisioningStatusListenerContainerFactory";

    @Bean
    public KafkaClientFactory kafkaClientFactory(KafkaProperties kafkaProperties) {
        return new KafkaClientFactory(kafkaProperties);
    }

    @Bean(STATUS_CONTAINER_FACTORY)
    public ConcurrentKafkaListenerContainerFactory<String, ServiceProvisioningStatusEvent> provisioningStatusListenerContainerFactory(
            KafkaClientFactory kafkaClientFactory) {
        return kafkaClientFactory.jsonListenerContainerFactory(ServiceProvisioningStatusEvent.class);
    }

    /** The orchestrator declares the topics of the saga it owns. */
    @Bean
    public KafkaAdmin.NewTopics provisioningTopics(@Value("${provisioning.topics.partitions:3}") int partitions,
                                                   @Value("${provisioning.topics.replicas:1}") short replicas) {
        return new KafkaAdmin.NewTopics(
                topic(KafkaTopics.TENANT_PROVISIONING, partitions, replicas),
                topic(KafkaTopics.TENANT_PROVISIONING_STATUS, partitions, replicas),
                topic(KafkaTopics.deadLetterTopic(KafkaTopics.TENANT_PROVISIONING_STATUS), partitions, replicas));
    }

    private static NewTopic topic(String name, int partitions, short replicas) {
        return TopicBuilder.name(name).partitions(partitions).replicas(replicas).build();
    }
}
