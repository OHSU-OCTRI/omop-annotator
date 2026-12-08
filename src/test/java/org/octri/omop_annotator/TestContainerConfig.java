package org.octri.omop_annotator;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.oracle.OracleContainer;

/**
 * Configuration that provides the test containers: MySQL for the application database and Oracle Free for the
 * synthetic OMOP database.
 * <p>
 * The application reads neither {@code spring.datasource.*} nor service connections, so MySQL is mapped to
 * {@code app.datasource.*} here and Oracle to {@code omop.datasource.*} by {@code @MockOmopDataSource}.
 *
 * @see <a href="https://testcontainers.com/">Testcontainers</a>
 * @see <a href="https://docs.spring.io/spring-boot/reference/testing/testcontainers.html">Spring Boot Reference:
 *      Testcontainers</a>
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestContainerConfig {

	@Bean
	@ServiceConnection(name = "mysql")
	public MySQLContainer mysqlContainer() {
		return new MySQLContainer("mysql:8.4");
	}

	/**
	 * Points the application database ({@code app.datasource.*}, migrated by Flyway) at the MySQL container.
	 */
	@Bean
	public DynamicPropertyRegistrar appDataSourceProperties(MySQLContainer mysql) {
		return registry -> {
			registry.add("app.datasource.url", mysql::getJdbcUrl);
			registry.add("app.datasource.username", mysql::getUsername);
			registry.add("app.datasource.password", mysql::getPassword);
			registry.add("app.datasource.driver-class-name", mysql::getDriverClassName);
		};
	}

	/**
	 * Not a service connection: a second JDBC connection would make Boot's single-datasource auto-configuration
	 * ambiguous.
	 */
	@Bean
	public OracleContainer oracleContainer() {
		return new OracleContainer("gvenzl/oracle-free:23-slim-faststart");
	}

}
