package dev.fraudplatform.generator;

import java.time.Clock;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.kafka.DefaultKafkaProducerFactoryCustomizer;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.support.serializer.JsonSerializer;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(GeneratorProperties.class)
public class EventGeneratorApplication {

    public static void main(String[] args) {
        SpringApplication.run(EventGeneratorApplication.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Serialise events with Spring Boot's ObjectMapper: ISO-8601 timestamps, no Java type headers. */
    @Bean
    @SuppressWarnings("unchecked")
    DefaultKafkaProducerFactoryCustomizer jsonValues(ObjectMapper mapper) {
        return factory -> {
            JsonSerializer<Object> serializer = new JsonSerializer<>(mapper);
            serializer.setAddTypeInfo(false);
            ((DefaultKafkaProducerFactory<Object, Object>) factory).setValueSerializer(serializer);
        };
    }

    @Bean
    AccountPopulation accountPopulation(GeneratorProperties props, Clock clock) {
        return AccountPopulation.create(props, clock);
    }

    @Bean
    SyntheticPaymentFactory syntheticPaymentFactory(GeneratorProperties props, AccountPopulation population, Clock clock) {
        return new SyntheticPaymentFactory(props, population, clock);
    }
}
