package com.example.resq.database;

import java.security.KeyStore;
import java.util.Arrays;

import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Builds the real Flyway auto-configuration without connecting: the migration itself is a no-op. */
class MigrationConnectionTlsTests {

    private static final String URL = "jdbc:postgresql://db.example.invalid:5432/postgres?sslmode=verify-full";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, FlywayAutoConfiguration.class))
            .withUserConfiguration(MigrationConnectionTls.class)
            .withBean(FlywayMigrationStrategy.class, () -> flyway -> { })
            .withPropertyValues(
                    "spring.datasource.url=" + URL,
                    "spring.datasource.username=runtime-user",
                    "spring.datasource.password=unused",
                    "spring.flyway.user=migration-user",
                    "spring.flyway.password=unused");

    /** The application sets only a Flyway user; the live test also sets a Flyway URL. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void migrationConnectionVerifiesTlsWithJavasTrustedRoots(boolean separateFlywayUrl) {
        var configured = separateFlywayUrl ? runner.withPropertyValues("spring.flyway.url=" + URL) : runner;
        configured.run(context -> {
            var dataSource = context.getBean(Flyway.class).getConfiguration().getDataSource();
            assertThat(dataSource).isInstanceOf(SimpleDriverDataSource.class);
            var migration = (SimpleDriverDataSource) dataSource;
            assertThat(migration.getUsername()).isEqualTo("migration-user");
            assertThat(migration.getUrl()).isEqualTo(URL);
            assertThat(migration.getConnectionProperties())
                    .containsEntry("sslmode", "verify-full")
                    .containsEntry("sslfactory", "org.postgresql.ssl.DefaultJavaSSLFactory")
                    .containsEntry("logServerErrorDetail", "false");
        });
    }

    /** Checks this JDK only; the machine that deploys ResQ needs the same root. */
    @Test
    void javaTrustsTheRootNeonCertificatesChainTo() throws Exception {
        var factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        var trusted = Arrays.stream(factory.getTrustManagers())
                .filter(X509TrustManager.class::isInstance)
                .flatMap(manager -> Arrays.stream(((X509TrustManager) manager).getAcceptedIssuers()))
                .map(certificate -> certificate.getSubjectX500Principal().getName());

        assertTrue(trusted.anyMatch(name -> name.startsWith("CN=ISRG Root X")));
    }
}
