package com.jobguard.job.persistence;

import java.util.Properties;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.LogManager;

import ch.qos.logback.classic.LoggerContext;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

/** The only real connection factory for both opt-in entry points. Never called by unit tests. */
final class PostgresItConnections {

    static Properties driverProperties(PostgresItSettings.Settings settings) {
        PostgresItSettings.validateSettings(settings);
        var properties = new Properties();
        if (settings.transport() == PostgresItSettings.Transport.LOCAL_LOOPBACK) {
            properties.setProperty("sslmode", "disable");
        } else {
            properties.setProperty("sslmode", "verify-full");
            properties.setProperty("sslfactory", "org.postgresql.ssl.LibPQFactory");
            properties.setProperty("sslhostnameverifier", "org.postgresql.ssl.PGjdbcHostnameVerifier");
        }
        properties.setProperty("gssEncMode", "disable");
        properties.setProperty("readOnlyMode", "transaction");
        properties.setProperty("connectTimeout", "5");
        properties.setProperty("socketTimeout", "20");
        properties.setProperty("ApplicationName", "jobguard-phase2f-" + settings.mode().name().toLowerCase(java.util.Locale.ROOT));
        properties.setProperty("options", "-c search_path=pg_catalog -c timezone=UTC -c statement_timeout=15000 "
                + "-c lock_timeout=10000 -c idle_in_transaction_session_timeout=20000");
        if (settings.rootCertificate() != null) {
            properties.setProperty("sslrootcert", settings.rootCertificate().toString());
        }
        return properties;
    }

    /** Only the dedicated database-test fork calls this with the global factory. */
    static void silenceSlf4j(ILoggerFactory factory) {
        if (!(factory instanceof LoggerContext context)) {
            throw new PostgresItSettings.Refusal("Unsupported logging backend; refusing connection diagnostics");
        }
        context.stop(); // Detach appenders and stop configuration-reload tasks before supplying credentials.
        context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME).setLevel(ch.qos.logback.classic.Level.OFF);
        context.getLoggerList().forEach(logger -> logger.setLevel(ch.qos.logback.classic.Level.OFF));
    }

    static HikariDataSource open(PostgresItSettings.Settings settings) {
        // Validate before logging changes, driver loading or pool creation, even for direct callers.
        PostgresItSettings.validateSettings(settings);
        silenceSlf4j(LoggerFactory.getILoggerFactory());
        Logger.getLogger("org.postgresql").setLevel(Level.OFF);
        var names = LogManager.getLogManager().getLoggerNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (name.equals("org.postgresql") || name.startsWith("org.postgresql.")) {
                Logger logger = LogManager.getLogManager().getLogger(name);
                if (logger != null) logger.setLevel(Level.OFF);
            }
        }
        java.sql.DriverManager.setLogWriter(null);
        var config = new HikariConfig();
        config.setPoolName("jobguard-postgres-opt-in");
        // Explicit driver prevents DriverManager selection of another JDBC implementation.
        config.setDriverClassName("org.postgresql.Driver");
        config.setJdbcUrl(settings.url());
        config.setUsername(settings.username());
        config.setPassword(settings.password());
        config.setMaximumPoolSize(settings.mode() == PostgresItSettings.Mode.ASSESS ? 1 : 4);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(5_000);
        config.setValidationTimeout(3_000);
        config.setInitializationFailTimeout(-1);
        config.setReadOnly(settings.mode() == PostgresItSettings.Mode.ASSESS);
        config.setDataSourceProperties(driverProperties(settings));
        return new HikariDataSource(config);
    }
}
