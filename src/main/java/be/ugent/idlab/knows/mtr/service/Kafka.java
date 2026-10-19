package be.ugent.idlab.knows.mtr.service;

import be.ugent.idlab.knows.mtr.MtrException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ExecutionException;
import java.util.function.BooleanSupplier;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.testcontainers.kafka.KafkaContainer;

/**
 * A Kafka broker in a Docker container, its image of the version of the Kafka client ({@code kafka.version} in the
 * pom). Before each case its topics are deleted; the feed of the case is published before the engine starts, so the
 * topic holds the whole stream and an engine reads it from the start.
 */
public final class Kafka extends ReservedService<KafkaContainer> {
    /** The broker address the upstream mappings name: {@code kafka://localhost/<topic>}, the default port. */
    static final String UPSTREAM_ADDRESS = "kafka://localhost/";

    /** How long a topic of the previous case may take to disappear before its name can be created again. */
    private static final Duration RECREATE_WAIT = Duration.ofSeconds(30);

    private final BooleanSupplier docker;

    Kafka(BooleanSupplier docker) {
        super("kafka");
        this.docker = docker;
    }

    @Override
    public String unavailable() {
        return docker.getAsBoolean() ? null : "Docker is not available";
    }

    @Override
    KafkaContainer start() {
        return startInDocker(new KafkaContainer("apache/kafka:" + clientVersion()));
    }

    /** Returns the version of the Kafka client, from the {@code kafka/kafka-version.properties} of its jar. */
    static String clientVersion() {
        try (InputStream in = KafkaProducer.class.getResourceAsStream("/kafka/kafka-version.properties")) {
            Properties properties = new Properties();
            if (in != null) {
                properties.load(in);
            }
            String version = properties.getProperty("version");
            if (version == null) {
                throw new MtrException("the Kafka client names no version in kafka/kafka-version.properties");
            }
            return version;
        } catch (IOException e) {
            throw new MtrException("cannot read the version of the Kafka client: " + e.getMessage(), e);
        }
    }

    @Override
    Session prepare(KafkaContainer started, Path workDir) throws ServiceException {
        String bootstrap = started.getBootstrapServers();
        try (Admin admin = admin(bootstrap)) {
            admin.deleteTopics(admin.listTopics().names().get()).all().get();
        } catch (ExecutionException e) {
            throw new ServiceException("cannot empty kafka: " + rootMessage(e), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted while emptying kafka", e);
        }
        return new Session() {
            @Override
            public Map<String, String> placeholders() {
                return Map.of(UPSTREAM_ADDRESS, "kafka://" + bootstrap + "/");
            }

            @Override
            public void feed(String topic, List<byte[]> messages) throws ServiceException {
                publish(bootstrap, topic, messages);
            }
        };
    }

    @Override
    void stop(KafkaContainer started) {
        started.close();
    }

    private static Admin admin(String bootstrap) {
        return Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap));
    }

    /**
     * Creates the topic with one partition, so the messages keep their order, and publishes the messages. A topic of
     * the same name that the previous case left is deleted in the background, so its creation is retried meanwhile.
     */
    private static void publish(String bootstrap, String topic, List<byte[]> messages) throws ServiceException {
        if (topic == null) {
            throw new ServiceException("the stream feed of a kafka case names no topic", null);
        }
        try (Admin admin = admin(bootstrap)) {
            long deadline = System.nanoTime() + RECREATE_WAIT.toNanos();
            while (true) {
                try {
                    admin.createTopics(List.of(new NewTopic(topic, 1, (short) 1))).all().get();
                    break;
                } catch (ExecutionException e) {
                    if (!(e.getCause() instanceof TopicExistsException) || System.nanoTime() > deadline) {
                        throw e;
                    }
                    Thread.sleep(200);
                }
            }
            Properties config = new Properties();
            config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrap);
            try (KafkaProducer<byte[], byte[]> producer = new KafkaProducer<>(config, new ByteArraySerializer(),
                    new ByteArraySerializer())) {
                for (byte[] message : messages) {
                    producer.send(new ProducerRecord<>(topic, message)).get();
                }
            }
        } catch (ExecutionException | RuntimeException e) {
            throw new ServiceException("cannot publish the feed on kafka topic " + topic + ": " + rootMessage(e), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MtrException("interrupted while publishing on kafka", e);
        }
    }
}
