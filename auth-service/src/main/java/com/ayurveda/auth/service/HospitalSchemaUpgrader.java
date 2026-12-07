package com.ayurveda.auth.service;

import java.util.List;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * On startup, applies any pending hospital-schema scripts to every existing {@code hosp_*} tenant schema,
 * so new scripts reach tenants created before they were added. Already-applied scripts are skipped
 * via {@code schema_migrations}; each schema is isolated so one failure does not block the others.
 */
@Slf4j
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
public class HospitalSchemaUpgrader implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;
    private final HospitalSchemaMigrator hospitalSchemaMigrator;

    @Override
    public void run(ApplicationArguments args) {
        List<String> schemas = jdbcTemplate.queryForList(
                "SELECT schema_name FROM information_schema.schemata WHERE schema_name LIKE 'hosp\\_%' ORDER BY schema_name",
                String.class);
        for (String schema : schemas) {
            try {
                log.info("Hospital schema upgrade {}: {}", schema, hospitalSchemaMigrator.migrate(schema));
            } catch (Exception ex) {
                log.error("Hospital schema upgrade failed for {}: {}", schema, ex.getMessage(), ex);
            }
        }
    }
}
