package org.octri.omop_annotator;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Test containers, shared by the whole run: MySQL (app database) and PostgreSQL (synthetic OMOP database).
 * Properties are registered by {@code AbstractE2eTest}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestContainerConfig {

	public static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

	public static final PostgreSQLContainer OMOP = new PostgreSQLContainer("postgres:17")
			.withInitScript("omop/schema.sql");

	@Bean
	@ServiceConnection(name = "mysql")
	public MySQLContainer mysqlContainer() {
		return MYSQL;
	}

	/**
	 * Not a service connection: a second one would make Boot's datasource auto-configuration ambiguous.
	 */
	@Bean
	public PostgreSQLContainer omopContainer() {
		return OMOP;
	}

	public static void start() {
		Startables.deepStart(MYSQL, OMOP).join();
	}

	public static void registerAppDataSource(DynamicPropertyRegistry registry) {
		registry.add("app.datasource.url", MYSQL::getJdbcUrl);
		registry.add("app.datasource.username", MYSQL::getUsername);
		registry.add("app.datasource.password", MYSQL::getPassword);
		registry.add("app.datasource.driver-class-name", MYSQL::getDriverClassName);
	}

}
