package dev.fraudplatform.generator;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import dev.fraudplatform.common.Topics;

/** Starts the app against an in-memory Kafka broker and checks what lands on both topics. */
@SpringBootTest(properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "generator.interval-ms=10",
        "generator.seed-accounts=false"
})
@EmbeddedKafka(partitions = 3, topics = {Topics.PAYMENTS_RAW, Topics.GROUND_TRUTH})
class EventGeneratorKafkaTest {

    @Autowired
    EmbeddedKafkaBroker broker;

    @Autowired
    ObjectMapper mapper;

    @Test
    void publishesPaymentsKeyedByAccountAndLabelsKeyedByTxn() throws Exception {
        List<ConsumerRecord<String, String>> payments = read(Topics.PAYMENTS_RAW, 50);
        List<ConsumerRecord<String, String>> labels = read(Topics.GROUND_TRUTH, 50);

        assertThat(payments).hasSizeGreaterThanOrEqualTo(50);
        for (ConsumerRecord<String, String> r : payments) {
            JsonNode e = mapper.readTree(r.value());
            assertThat(r.key()).isEqualTo(e.get("accountId").asText());
            assertThat(e.get("ts").asText()).matches("\\d{4}-\\d{2}-\\d{2}T.*Z");   // ISO-8601, not epoch numbers
            assertThat(e.has("pattern")).as("payment events must not carry the label").isFalse();
            assertThat(r.headers().lastHeader("__TypeId__")).isNull();
        }
        assertThat(labels).hasSizeGreaterThanOrEqualTo(50);
        for (ConsumerRecord<String, String> r : labels) {
            JsonNode l = mapper.readTree(r.value());
            assertThat(r.key()).isEqualTo(l.get("txnId").asText());
            assertThat(l.get("pattern").asText()).isNotBlank();
        }
    }

    private List<ConsumerRecord<String, String>> read(String topic, int atLeast) {
        Map<String, Object> props = KafkaTestUtils.consumerProps("test-" + topic, "false", broker);
        props.put("auto.offset.reset", "earliest");
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, topic);
            List<ConsumerRecord<String, String>> out = new ArrayList<>();
            long deadline = System.currentTimeMillis() + 20_000;
            while (out.size() < atLeast && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(out::add);
            }
            return out;
        }
    }
}
