# Aegis Bugle

Aegis-bugle is a Spring Boot starter designed to help applications seamlessly produce event messages to multiple message brokers (Kafka, Pulsar, RabbitMQ). It creates a unified abstraction layer, allowing for easy switching between broker implementations through configuration.

Additionally, Aegis-bugle provides a standardized mechanism for applications to send failure alerts to a dedicated topic on the configured broker, ensuring operational visibility into processing errors.

## Features

-   **Multi-Broker Support**: Seamlessly switch between Kafka, Pulsar, and RabbitMQ using simple configuration properties.
-   **Unified Publishing Interface**: Use a consistent API for publishing messages regardless of the underlying broker.
-   **Failure Alerting**: Built-in support for raising standard failure alerts with severity levels, error codes, and exception details.
-   **Auto-Configuration**: Zero boilerplate setup with intelligent defaults based on the selected broker type.
-   **Environment Awareness**: Tag alerts with the running environment (DEV, STAGING, PROD, etc.).

## Installation

Add the dependency to your `pom.xml`:

```xml
<dependency>
    <groupId>io.github.code-string</groupId>
    <artifactId>aegis-bugle-spring-boot-starter</artifactId>
    <version>1.0.0</version>
</dependency>
```

You will also need to include the specific client library for your chosen broker (e.g., `spring-kafka`, `spring-boot-starter-pulsar`, or `spring-boot-starter-amqp`).

Where Maven finds the artifact depends on where it is hosted.

### From Maven Central

No extra setup is needed: Maven Central is Maven's default repository. Add the dependency above with a released version, such as `1.0.0`, not a `-SNAPSHOT` version.

Snapshot versions are not served from the main Central repository. To use one, add the Central snapshots repository to your `pom.xml`:

```xml
<repositories>
    <repository>
        <id>central-snapshots</id>
        <url>https://central.sonatype.com/repository/maven-snapshots/</url>
        <releases><enabled>false</enabled></releases>
        <snapshots><enabled>true</enabled></snapshots>
    </repository>
</repositories>
```

### From GitHub Packages

GitHub Packages requires authentication to download Maven packages, even public ones.

1. Create a GitHub personal access token (classic) with the `read:packages` scope.

2. Add your credentials to `~/.m2/settings.xml`. The server `id` must match the repository `id` in step 3:

   ```xml
   <settings>
       <servers>
           <server>
               <id>github-aegis-bugle</id>
               <username>YOUR_GITHUB_USERNAME</username>
               <password>${env.GITHUB_TOKEN}</password>
           </server>
       </servers>
   </settings>
   ```

   Then export the token in your shell (`export GITHUB_TOKEN=...`). Never commit a token to your project.

3. Add the repository to your project's `pom.xml`:

   ```xml
   <repositories>
       <repository>
           <id>github-aegis-bugle</id>
           <url>https://maven.pkg.github.com/code-string/aegis-bugle</url>
           <snapshots><enabled>true</enabled></snapshots>
       </repository>
   </repositories>
   ```

4. Add the dependency shown above. Both release and `-SNAPSHOT` versions can be downloaded from GitHub Packages.

In GitHub Actions you can usually use the built-in `GITHUB_TOKEN` instead of a personal token. This works if the package grants your repository read access (package settings → *Manage Actions access*) and the workflow has `permissions: packages: read`.

## Configuration

Configure Aegis-bugle in your `application.yml` or `application.properties`.

### Common Configuration

```yaml
aegis:
  bugle:
    enabled: true                   # Enable or disable the starter (default: true)
    service-name: "my-service"      # Mandatory: Name of your service
    broker-type: KAFKA              # Options: KAFKA, PULSAR, RABBITMQ
    environment: LOCAL              # Options: LOCAL, DEV, STAGING, SYSTEST, PROD
    failure:
      enabled: true                 # Enable failure alerting (default: true)
      destination: "failures"       # Topic/routing key for failure alerts
```

### Kafka Configuration

```yaml
aegis:
  bugle:
    broker-type: KAFKA
    kafka:
      bootstrap-servers: "localhost:9092"
      key-serializer: "org.apache.kafka.common.serialization.StringSerializer"
      value-serializer: "org.apache.kafka.common.serialization.StringSerializer"
```

### Pulsar Configuration

```yaml
aegis:
  bugle:
    broker-type: PULSAR
    pulsar:
      service-url: "pulsar://localhost:6650"
      operation-timeout-ms: 10000
      connection-timeout-ms: 10000
```

### RabbitMQ Configuration

```yaml
aegis:
  bugle:
    broker-type: RABBITMQ
    rabbitmq:
      host: "localhost"
      port: 5672
      username: "guest"
      password: "guest"
      virtual-host: "/"
      default-exchange: "my.exchange" # Required for publishing
```

## Usage

### Raising Failure Alerts

Inject the `BugleFailureAlertUseCase` to send standardized alerts.

```java
import io.github.codestring.aegisbugle.application.port.in.BugleFailureAlertUseCase;
import io.github.codestring.aegisbugle.application.core.model.BugleEvent;
import io.github.codestring.aegisbugle.application.core.model.AlertSeverity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MyService {

    private final BugleFailureAlertUseCase failureAlertUseCase;

    public void processData(String data) {
        try {
            // Processing logic...
        } catch (Exception e) {
            BugleEvent event = BugleEvent.builder()
                    .topic("my-failure-topic") // Topic to publish alert to
                    .errorCode("ERR_001")
                    .errorMessage("Failed to process data")
                    .exceptionType(e.getClass().getName())
                    .severity(AlertSeverity.HIGH) // LOW, MEDIUM, HIGH, CRITICAL
                    // RabbitMQ specific
                    .exchange("my.exchange")
                    .routingKey("my.routing.key") 
                    .build();

            failureAlertUseCase.raiseFailureAlert(event);
        }
    }
}
```


### Publishing Custom Events

Inject `BuglePublisher` to publish any object. It is serialized as JSON.

```java
import io.github.codestring.aegisbugle.application.port.out.BuglePublisher;

@Service
@RequiredArgsConstructor
public class OrderEvents {

    private final BuglePublisher publisher;

    public void orderCreated(OrderCreated event) {
        publisher.sendAlert(event, "orders", "orders.created");
    }
}
```

The same call works with every broker:

| Broker   | `"orders"` (second argument)                                          | `"orders.created"` (third argument) |
|----------|-----------------------------------------------------------------------|-------------------------------------|
| Kafka    | Topic                                                                 | Ignored                             |
| Pulsar   | Topic                                                                 | Ignored                             |
| RabbitMQ | Exchange (`null` uses `aegis.bugle.rabbitmq.default-exchange`)        | Routing key (required)              |

The two-argument form `sendAlert(event, topic)` also works on Kafka and Pulsar. RabbitMQ cannot publish without a routing key, so there this form only accepts an `AlertEvent`, which carries its own routing key. Any other event throws `UnsupportedOperationException`.
