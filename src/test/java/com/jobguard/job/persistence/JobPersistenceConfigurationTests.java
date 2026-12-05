package com.jobguard.job.persistence;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.support.JdbcTransactionManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class JobPersistenceConfigurationTests {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(JobPersistenceConfiguration.class)
            .withBean(ObjectMapper.class, ObjectMapper::new);

    @Test
    void repositoryIsAbsentUnlessExplicitlyEnabled() {
        runner.run(context -> {
            assertThat(context).hasNotFailed().doesNotHaveBean(JdbcJobRepository.class)
                    .doesNotHaveBean(DataSource.class);
        });
    }

    @Test
    void enablingWithoutSuppliedDataSourceFailsRatherThanConnectingImplicitly() {
        runner.withPropertyValues("jobguard.persistence.enabled=true")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void enabledWiringUsesSuppliedDataSourceWithoutOpeningConnectionAtStartup() {
        var dataSource = mock(DataSource.class);
        runner.withPropertyValues("jobguard.persistence.enabled=true")
                .withBean(DataSource.class, () -> dataSource)
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(JdbcJobRepository.class);
                    assertThat(context.getBean(JdbcTransactionManager.class).isValidateExistingTransaction()).isTrue();
                    verifyNoInteractions(dataSource);
                });
    }
}
