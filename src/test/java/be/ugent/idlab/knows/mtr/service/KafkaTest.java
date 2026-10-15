package be.ugent.idlab.knows.mtr.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Kafka broker in Docker, fed the way the stream cases are. This test pulls an image and starts a container, so it
 * runs only with {@code -Dmtr.docker=true}.
 */
@EnabledIfSystemProperty(named = "mtr.docker", matches = "true")
class KafkaTest {
    @TempDir
    Path tmp;

    @Test
    void theFeedIsOnTheTopicBeforeTheEngineStartsAndEachCaseStartsWithoutTopics() throws Exception {
        try (Kafka kafka = new Kafka(() -> true)) {
            String bootstrap;
            try (Service.Session session = kafka.open(tmp)) {
                String address = session.placeholders().get(Kafka.UPSTREAM_ADDRESS);
                assertTrue(address.matches("kafka://[^/]+:\\d+/"), address);
                bootstrap = address.substring("kafka://".length(), address.length() - 1);
                session.feed("topic", List.of("first".getBytes(StandardCharsets.UTF_8),
                        "second".getBytes(StandardCharsets.UTF_8)));
                assertEquals(List.of("first", "second"), read(bootstrap, "topic", 2));
                assertThrows(ServiceException.class, () -> session.feed(null, List.of()));
            }
            try (Service.Session session = kafka.open(tmp);
                    Admin admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap))) {
                assertEquals(0, admin.listTopics().names().get().size(), "the topics of the previous case are gone");
            }
        }
    }

    private static List<String> read(String bootstrap, String topic, int count) {
        List<String> values = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap, ConsumerConfig.GROUP_ID_CONFIG, "test",
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest"), new StringDeserializer(),
                new StringDeserializer())) {
            consumer.subscribe(List.of(topic));
            long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (values.size() < count && System.nanoTime() < end) {
                for (ConsumerRecord<String, String> consumed : consumer.poll(Duration.ofMillis(500))) {
                    values.add(consumed.value());
                }
            }
        }
        return values;
    }
}
