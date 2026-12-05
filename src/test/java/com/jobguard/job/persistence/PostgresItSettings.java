package com.jobguard.job.persistence;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Pure local validation: no driver loading, DNS, sockets, or DataSource creation. */
final class PostgresItSettings {

    static final String PREFIX = "JOBGUARD_IT_";
    static final List<String> REQUIRED = List.of("JDBC_URL", "DB_USERNAME", "DB_PASSWORD",
            "AUTHORIZED", "DISPOSABLE_CONFIRMED", "EXPECTED_DATABASE", "EXPECTED_HOST");

    enum Mode { EXECUTE, ASSESS }
    enum Transport { REMOTE_TLS, LOCAL_LOOPBACK }

    static final String LOCAL_HOST = "127.0.0.1";
    static final String LOCAL_DATABASE = "jobguard_it_local_001";
    static final String LOCAL_URL = "jdbc:postgresql://127.0.0.1:55432/jobguard_it_local_001";

    record Gate(Optional<Settings> settings, String reason) {
    }

    record Settings(String url, String username, String password, String database,
                    String host, Path rootCertificate, Mode mode, Transport transport) {
        Settings(String url, String username, String password, String database,
                 String host, Path rootCertificate, Mode mode) {
            this(url, username, password, database, host, rootCertificate, mode, Transport.REMOTE_TLS);
        }
        Settings(String url, String username, String password, String database,
                 String host, Path rootCertificate) {
            this(url, username, password, database, host, rootCertificate, Mode.EXECUTE);
        }
        @Override
        public String toString() {
            return "Postgres IT settings [all connection details redacted]";
        }
    }

    static Gate forProfiles(Map<String, String> environment, Mode mode,
                            boolean executionProfile, boolean assessmentProfile) {
        boolean active = mode == Mode.ASSESS
                ? assessmentProfile && !executionProfile : executionProfile && !assessmentProfile;
        return evaluate(environment, active, mode);
    }

    static Gate evaluate(Map<String, String> environment, boolean profileActive) {
        return evaluate(environment, profileActive, Mode.EXECUTE);
    }

    static Gate evaluateAssessment(Map<String, String> environment, boolean profileActive) {
        return evaluate(environment, profileActive, Mode.ASSESS);
    }

    private static Gate evaluate(Map<String, String> environment, boolean profileActive, Mode mode) {
        if (!profileActive) {
            return skipped("Requested PostgreSQL profile is inactive or conflicts with the other mode");
        }
        var required = new java.util.ArrayList<>(REQUIRED);
        required.add("MODE");
        if (mode == Mode.ASSESS) {
            required.remove("AUTHORIZED");
            required.add("ASSESSMENT_AUTHORIZED");
        }
        var missing = required.stream().map(name -> PREFIX + name)
                .filter(name -> environment.get(name) == null || environment.get(name).isBlank()).toList();
        if (!missing.isEmpty()) {
            return skipped("Missing required environment variables: " + String.join(", ", missing));
        }
        String expectedMode = mode == Mode.ASSESS ? "assess" : "execute";
        if (!expectedMode.equals(environment.get(PREFIX + "MODE"))) {
            return skipped("Explicit mode does not match the selected entry point");
        }
        String consent = mode == Mode.ASSESS ? "ASSESSMENT_AUTHORIZED" : "AUTHORIZED";
        String otherConsent = mode == Mode.ASSESS ? "AUTHORIZED" : "ASSESSMENT_AUTHORIZED";
        if ("true".equals(environment.get(PREFIX + otherConsent))) {
            throw new Refusal("Assessment and execution authorizations must not be combined");
        }
        if (!"true".equals(environment.get(PREFIX + consent))
                || !"true".equals(environment.get(PREFIX + "DISPOSABLE_CONFIRMED"))) {
            return skipped("Explicit authorization and disposable-target confirmation are required");
        }
        String url = environment.get(PREFIX + "JDBC_URL");
        String database = environment.get(PREFIX + "EXPECTED_DATABASE");
        String host = environment.get(PREFIX + "EXPECTED_HOST");
        Transport transport = transport(environment.get(PREFIX + "TRANSPORT"));
        validateTarget(url, database, host, transport);
        // Remote TLS is pinned by the factory; local plaintext requires exact loopback opt-in.
        Path certificate = null;
        String root = environment.get(PREFIX + "SSL_ROOT_CERT");
        if (root != null && !root.isBlank()) {
            if (transport == Transport.LOCAL_LOOPBACK) {
                throw new Refusal("Local loopback mode does not accept TLS overrides");
            }
            try {
                certificate = Path.of(root);
                if (!Files.isRegularFile(certificate) || !Files.isReadable(certificate)) {
                    throw new Refusal("SSL_ROOT_CERT must be a readable certificate file");
                }
            } catch (java.nio.file.InvalidPathException invalid) {
                throw new Refusal("Invalid SSL_ROOT_CERT path; details withheld");
            }
        }
        return new Gate(Optional.of(new Settings(url, environment.get(PREFIX + "DB_USERNAME"),
                environment.get(PREFIX + "DB_PASSWORD"), database, host, certificate, mode, transport)), "authorized");
    }

    private static Transport transport(String value) {
        if (value == null || value.equals("remote-tls")) return Transport.REMOTE_TLS;
        if (value.equals("local-loopback")) return Transport.LOCAL_LOOPBACK;
        throw new Refusal("Unrecognized PostgreSQL transport; details withheld");
    }

    static void validateSettings(Settings settings) {
        if (settings == null || settings.mode() == null || settings.transport() == null
                || settings.username() == null || settings.username().isBlank()
                || settings.password() == null || settings.password().isBlank()) {
            throw new Refusal("Incomplete PostgreSQL connection settings; details withheld");
        }
        validateTarget(settings.url(), settings.database(), settings.host(), settings.transport());
        if (settings.rootCertificate() != null) {
            if (settings.transport() == Transport.LOCAL_LOOPBACK) {
                throw new Refusal("Local loopback mode does not accept TLS overrides");
            }
            if (!Files.isRegularFile(settings.rootCertificate()) || !Files.isReadable(settings.rootCertificate())) {
                throw new Refusal("SSL_ROOT_CERT must be a readable certificate file");
            }
        }
    }

    static void validateTarget(String url, String database, String host, Transport transport) {
        if (url == null || database == null || host == null || transport == null) {
            throw new Refusal("Incomplete PostgreSQL target; details withheld");
        }
        if (transport == Transport.LOCAL_LOOPBACK) {
            // Exact string matching rejects aliases, encoded variants, extra properties and sockets.
            if (!LOCAL_URL.equals(url) || !LOCAL_HOST.equals(host) || !LOCAL_DATABASE.equals(database)) {
                throw new Refusal("Local loopback requires the exact approved host, port and test database");
            }
            return;
        }
        if (!database.matches("jobguard_it_[a-z0-9_]{8,48}")) {
            throw new Refusal("EXPECTED_DATABASE must identify a dedicated JobGuard IT database");
        }
        URI parsed;
        try {
            if (!url.startsWith("jdbc:postgresql://")) {
                throw new IllegalArgumentException();
            }
            parsed = URI.create(url.substring(5));
        } catch (IllegalArgumentException invalid) {
            throw new Refusal("Invalid PostgreSQL JDBC URL; details withheld");
        }
        if (parsed.getHost() == null || parsed.getUserInfo() != null || parsed.getFragment() != null
                || !parsed.getHost().equalsIgnoreCase(host)
                || !parsed.getRawPath().equals("/" + database)
                || parsed.getPort() == 0 || parsed.getPort() > 65535
                || (parsed.getRawQuery() != null && !parsed.getRawQuery().equals("sslmode=verify-full"))) {
            throw new Refusal("JDBC URL must match the approved single host/database and allow only verified TLS");
        }
    }

    private static Gate skipped(String reason) {
        return new Gate(Optional.empty(), "PostgreSQL IT skipped before connection: " + reason);
    }

    static final class Refusal extends IllegalStateException {
        Refusal(String safeMessage) {
            super(safeMessage);
        }
    }
}
