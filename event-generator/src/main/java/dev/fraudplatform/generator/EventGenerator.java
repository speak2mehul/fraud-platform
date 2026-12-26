package dev.fraudplatform.generator;

import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import dev.fraudplatform.common.GroundTruthLabel;
import dev.fraudplatform.common.PaymentEvent;
import dev.fraudplatform.common.Topics;

/** Publishes one synthetic payment per tick, and its label to a separate topic. */
@Component
@ConditionalOnProperty(prefix = "generator", name = "enabled", havingValue = "true", matchIfMissing = true)
class EventGenerator {

    private static final Logger log = LoggerFactory.getLogger(EventGenerator.class);

    private final KafkaTemplate<String, Object> kafka;
    private final SyntheticPaymentFactory factory;
    private final AtomicLong sent = new AtomicLong();
    private final AtomicLong fraud = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private long lastReported;

    EventGenerator(KafkaTemplate<String, Object> kafka, SyntheticPaymentFactory factory) {
        this.kafka = kafka;
        this.factory = factory;
    }

    @Scheduled(fixedRateString = "${generator.interval-ms:200}")
    void emit() {
        SyntheticPaymentFactory.GeneratedPayment p = factory.next();
        PaymentEvent event = p.event();
        GroundTruthLabel label = p.label();

        // Key by account keeps each account's payments in order on one partition.
        kafka.send(Topics.PAYMENTS_RAW, event.accountId(), event).whenComplete((r, ex) -> {
            if (ex != null) {
                failed.incrementAndGet();
                log.warn("Could not publish {}: {}", event.txnId(), ex.getMessage());
            }
        });
        kafka.send(Topics.GROUND_TRUTH, label.txnId(), label);

        sent.incrementAndGet();
        if (label.fraud()) {
            fraud.incrementAndGet();
        }
    }

    @Scheduled(fixedRate = 10_000, initialDelay = 10_000)
    void report() {
        long total = sent.get();
        long delta = total - lastReported;
        lastReported = total;
        log.info("Published {} payments ({}/s over the last 10 s), fraud share {}%, failed sends {}",
                total, "%.1f".formatted(delta / 10.0),
                total == 0 ? "0.0" : "%.1f".formatted(100.0 * fraud.get() / total), failed.get());
    }
}
