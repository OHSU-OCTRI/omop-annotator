package org.octri.omop_annotator;

import static org.octri.omop_annotator.e2e.PlaywrightExtension.setting;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.oracle.OracleContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Test containers, shared by the whole run: MySQL (app database) and Oracle Free (synthetic OMOP database).
 * Images can be overridden with {@code e2e.mysql-image} and {@code e2e.oracle-image} (or {@code E2E_MYSQL_IMAGE},
 * {@code E2E_ORACLE_IMAGE}). Properties are registered by {@code AbstractE2eTest}.
 * <p>
 * Defaults are pinned to multi-platform digests so a re-pointed tag can't change them. To update, run
 * {@code docker buildx imagetools inspect <image:tag>} and copy its {@code Digest}.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestContainerConfig {

	/** mysql:8.4 */
	private static final String MYSQL_IMAGE = "mysql@sha256:32e5836cf9530d670b55a27114f647c7d6bca27efacb87b47f83b41e7362c378";

	/** gvenzl/oracle-free:23-slim-faststart */
	private static final String ORACLE_IMAGE = "gvenzl/oracle-free@sha256:cebd977833411a42170777d8e9ccf616a028a2bb137ae96498354ab6c7510268";

	public static final MySQLContainer MYSQL = new MySQLContainer(
			image("e2e.mysql-image", MYSQL_IMAGE, "mysql"));

	public static final OracleContainer ORACLE = new OracleContainer(
			image("e2e.oracle-image", ORACLE_IMAGE, "gvenzl/oracle-free"))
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
	public OracleContainer oracleContainer() {
		return ORACLE;
	}

	public static void start() {
		Startables.deepStart(MYSQL, ORACLE).join();
	}

	public static void registerAppDataSource(DynamicPropertyRegistry registry) {
		registry.add("app.datasource.url", MYSQL::getJdbcUrl);
		registry.add("app.datasource.username", MYSQL::getUsername);
		registry.add("app.datasource.password", MYSQL::getPassword);
		registry.add("app.datasource.driver-class-name", MYSQL::getDriverClassName);
	}

	/** Lets a mirror or other tag stand in for the image Testcontainers expects. */
	private static DockerImageName image(String key, String defaultImage, String expectedImage) {
		return DockerImageName.parse(setting(key, defaultImage)).asCompatibleSubstituteFor(expectedImage);
	}

}
