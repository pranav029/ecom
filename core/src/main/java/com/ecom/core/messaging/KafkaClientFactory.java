package com.ecom.core.messaging;

import com.ecom.core.constants.KafkaTopics;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import org.springframework.kafka.support.serializer.DelegatingByTypeSerializer;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Builds Kafka clients for the event contracts in {@code com.ecom.core.events}.
 * <ul>
 *     <li>Payloads are plain JSON (Jackson 3). No Java class names travel in headers: each consumer
 *     names the type it expects, so producers and consumers can evolve their class names independently.</li>
 *     <li>Producers use {@code acks=all} with idempotence enabled.</li>
 *     <li>Consumers retry a failing record with exponential back-off, then publish it to
 *     {@code <topic>.dlt} so that one poison message cannot block a partition. A record that cannot be
 *     deserialized goes to the dead-letter topic straight away.</li>
 * </ul>
 * The clients built here are deliberately not registered as {@code ProducerFactory}, {@code KafkaTemplate}
 * or {@code ConsumerFactory} beans: doing that would switch off Spring Boot's auto-configured defaults.
 * This bean owns the producer factories it creates and closes them on shutdown.
 */
@Slf4j
public class KafkaClientFactory implements DisposableBean {

    private static final int MAX_RETRIES = 4;
    private static final long INITIAL_BACKOFF_MS = 1_000;
    private static final long MAX_BACKOFF_MS = 10_000;

    private final KafkaProperties kafkaProperties;
    private final List<DefaultKafkaProducerFactory<?, ?>> producerFactories = new CopyOnWriteArrayList<>();

    public KafkaClientFactory(KafkaProperties kafkaProperties) {
        this.kafkaProperties = kafkaProperties;
    }

    /** A template that writes values as JSON, with String keys. */
    public <V> KafkaTemplate<String, V> jsonTemplate() {
        DefaultKafkaProducerFactory<String, V> factory = new DefaultKafkaProducerFactory<>(
                reliableProducerProperties(), new StringSerializer(), new JacksonJsonSerializer<V>().noTypeInfo());
        producerFactories.add(factory);
        return new KafkaTemplate<>(factory);
    }

    /**
     * A listener container factory whose records are deserialized as {@code payloadType}, with retries
     * and dead-lettering. Reference it by bean name in {@code @KafkaListener(containerFactory = ...)}.
     */
    public <T> ConcurrentKafkaListenerContainerFactory<String, T> jsonListenerContainerFactory(Class<T> payloadType) {
        Map<String, Object> props = kafkaProperties.buildConsumerProperties();
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.putIfAbsent(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        DefaultKafkaConsumerFactory<String, T> consumerFactory = new DefaultKafkaConsumerFactory<>(props,
                new ErrorHandlingDeserializer<>(new StringDeserializer()),
                new ErrorHandlingDeserializer<>(new JacksonJsonDeserializer<>(payloadType, false)));

        ConcurrentKafkaListenerContainerFactory<String, T> factory = new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.setCommonErrorHandler(deadLetterErrorHandler());
        return factory;
    }

    private DefaultErrorHandler deadLetterErrorHandler() {
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(deadLetterTemplate(),
                // Partition -1 lets Kafka choose, so the DLT does not need as many partitions as the source topic.
                (consumerRecord, ex) -> {
                    log.error("Sending record from {} (key {}) to dead-letter topic", consumerRecord.topic(),
                            consumerRecord.key(), ex);
                    return new TopicPartition(KafkaTopics.deadLetterTopic(consumerRecord.topic()), -1);
                });

        ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(MAX_RETRIES);
        backOff.setInitialInterval(INITIAL_BACKOFF_MS);
        backOff.setMultiplier(2.0);
        backOff.setMaxInterval(MAX_BACKOFF_MS);

        return new DefaultErrorHandler(recoverer, backOff);
    }

    /**
     * Dead-lettered values are either the raw bytes of a record that could not be deserialized,
     * or an already deserialized payload that kept failing. Both must be serializable.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private KafkaTemplate<Object, Object> deadLetterTemplate() {
        Map<Class<?>, Serializer<?>> valueSerializers = new LinkedHashMap<>();
        valueSerializers.put(byte[].class, new ByteArraySerializer());
        valueSerializers.put(Object.class, new JacksonJsonSerializer<>().noTypeInfo());

        DefaultKafkaProducerFactory<Object, Object> factory = new DefaultKafkaProducerFactory<>(
                reliableProducerProperties(),
                (Serializer) new StringSerializer(),
                new DelegatingByTypeSerializer(valueSerializers, true));
        producerFactories.add(factory);
        return new KafkaTemplate<>(factory);
    }

    private Map<String, Object> reliableProducerProperties() {
        Map<String, Object> props = kafkaProperties.buildProducerProperties();
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        return props;
    }

    @Override
    public void destroy() {
        producerFactories.forEach(DefaultKafkaProducerFactory::destroy);
    }
}
