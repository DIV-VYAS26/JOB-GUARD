package com.jobguard.job.persistence;

import javax.sql.DataSource;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;

/** Opt-in wiring only; this configuration does not create or configure a DataSource. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "jobguard.persistence.enabled", havingValue = "true")
public class JobPersistenceConfiguration {

    @Bean
    JdbcJobRepository jdbcJobRepository(DataSource dataSource, ObjectMapper mapper,
                                       JdbcTransactionManager jobTransactionManager) {
        return new JdbcJobRepository(new NamedParameterJdbcTemplate(dataSource), jobTransactionManager, mapper);
    }

    @Bean
    JdbcTransactionManager jobTransactionManager(DataSource dataSource) {
        var manager = new JdbcTransactionManager(dataSource);
        // Do not silently join an existing transaction with incompatible isolation/read-only settings.
        manager.setValidateExistingTransaction(true);
        return manager;
    }
}
