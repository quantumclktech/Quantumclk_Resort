package com.quantumclk.erp.events;

import java.time.Clock;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.json.JsonMapper;

/**
 * Wires ADR-008 into any service that has this module, a DataSource and Kafka: {@link OutboxWriter},
 * {@link OutboxRelay} + its runner, {@link IdempotentConsumer}, and the dead-letter error handler that Boot applies
 * to every {@code @KafkaListener}. Each bean can be replaced by the service.
 */
@AutoConfiguration(afterName = {
        "org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration",
        "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration"})
@EnableConfigurationProperties(ErpEventsProperties.class)
public class ErpEventsAutoConfiguration {

    // Own mapper: the wire format must not change with a service's Jackson settings (EventEnvelope).
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Bean
    @ConditionalOnMissingBean
    OutboxWriter outboxWriter(JdbcTemplate jdbc, ErpEventsProperties props) {
        return new OutboxWriter(jdbc, JSON, props.schema(), Clock.systemUTC());
    }

    @Bean
    @ConditionalOnMissingBean
    @SuppressWarnings("unchecked")
    OutboxRelay outboxRelay(JdbcTemplate jdbc, PlatformTransactionManager txManager, KafkaTemplate<?, ?> kafka,
                            ErpEventsProperties props) {
        // Boot's KafkaTemplate uses String serializers unless a service changes them; the outbox sends text.
        return new OutboxRelay(jdbc, new TransactionTemplate(txManager), (KafkaOperations<String, String>) kafka, JSON,
                props.schema(), props.relay().batchSize(), props.relay().sendTimeout());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(name = "erp.events.relay.enabled", matchIfMissing = true)
    OutboxRelayRunner outboxRelayRunner(OutboxRelay relay, ErpEventsProperties props) {
        return new OutboxRelayRunner(relay, props.relay().interval(), props.outboxRetention());
    }

    @Bean
    @ConditionalOnMissingBean
    IdempotentConsumer idempotentConsumer(JdbcTemplate jdbc, PlatformTransactionManager txManager, ErpEventsProperties props) {
        return new IdempotentConsumer(jdbc, new TransactionTemplate(txManager), props.schema());
    }

    @Bean
    @ConditionalOnMissingBean(CommonErrorHandler.class)
    CommonErrorHandler erpEventsErrorHandler(KafkaTemplate<?, ?> kafka, ErpEventsProperties props) {
        return DeadLetters.errorHandler(kafka, props.consumer().backoff());
    }
}
