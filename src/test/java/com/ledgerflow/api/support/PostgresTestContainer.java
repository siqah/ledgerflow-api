package com.ledgerflow.api.support;

import org.springframework.boot.test.util.TestPropertyValues;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * One PostgreSQL container for the whole test JVM. Spring contexts share it via
 * {@link Initializer} so Testcontainers does not need a manually provisioned database.
 */
public final class PostgresTestContainer {

    public static final PostgreSQLContainer<?> POSTGRES;

    static {
        // Docker 29+ rejects docker-java's default negotiated API (1.32). 1.44 is supported by the client.
        System.setProperty("api.version", "1.44");
        POSTGRES = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
                .withDatabaseName("ledgerflow")
                .withUsername("ledgerflow")
                .withPassword("ledgerflow");
        POSTGRES.start();
    }

    private PostgresTestContainer() {
    }

    public static class Initializer implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext applicationContext) {
            TestPropertyValues.of(
                    "spring.datasource.url=" + POSTGRES.getJdbcUrl(),
                    "spring.datasource.username=" + POSTGRES.getUsername(),
                    "spring.datasource.password=" + POSTGRES.getPassword()
            ).applyTo(applicationContext.getEnvironment());
        }
    }
}
