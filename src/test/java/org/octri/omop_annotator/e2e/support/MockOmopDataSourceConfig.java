package org.octri.omop_annotator.e2e.support;

import java.nio.file.Path;
import java.util.UUID;

import org.octri.omop_annotator.TestContainerConfig;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;

import com.zaxxer.hikari.HikariDataSource;

/**
 * OMOP test properties, and guards that refuse to start if real OMOP settings or data could be reached.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MockOmopDataSourceConfig {

	/** {@code omop.data.refreshDate}; also the synthetic seed's reference date. */
	public static final String REFRESH_DATE = "2026-01-01";

	/** Never the default {@code search_indices}, which may index real notes. */
	public static final Path SEARCH_INDEX_PARENT = Path.of("target", "e2e-search-indices");

	private static final String SEARCH_INDEX_ROOT = SEARCH_INDEX_PARENT.resolve(UUID.randomUUID().toString())
			.toString();

	public static void registerOmopDataSource(DynamicPropertyRegistry registry) {
		var oracle = TestContainerConfig.ORACLE;
		registry.add("omop.datasource.url", oracle::getJdbcUrl);
		registry.add("omop.datasource.username", oracle::getUsername);
		registry.add("omop.datasource.password", oracle::getPassword);
		registry.add("omop.datasource.driver-class-name", oracle::getDriverClassName);
		registry.add("omop.hibernate.dialect", () -> "org.hibernate.dialect.OracleDialect");
		registry.add("omop.data.refreshDate", () -> REFRESH_DATE);
		registry.add("search.backend-directory-root", () -> SEARCH_INDEX_ROOT);
	}

	/** Profile that imports a developer's {@code dev.properties} (see {@code application.properties}). */
	private static final String LOCAL_PROFILE = "local";

	/** Runs before any bean is created. */
	@Bean
	public static BeanFactoryPostProcessor devPropertiesGuard() {
		return beanFactory -> {
			var environment = beanFactory.getBean(ConfigurableEnvironment.class);
			if (environment.matchesProfiles(LOCAL_PROFILE)) {
				throw new IllegalStateException("E2E tests must not run with profile '" + LOCAL_PROFILE
						+ "', which loads dev.properties; unset SPRING_PROFILES_ACTIVE");
			}
			// Imports outside the profile, e.g. SPRING_CONFIG_IMPORT
			environment.getPropertySources().stream()
					.filter(source -> source.getName().contains("dev.properties"))
					.findAny()
					.ifPresent(source -> {
						throw new IllegalStateException("E2E tests must not load dev.properties: " + source.getName());
					});
		};
	}

	/** Runs before the OMOP entity manager connects or opens the index. */
	@Bean
	public static BeanPostProcessor omopDataSourceGuard(Environment environment) {
		return new BeanPostProcessor() {

			@Override
			public Object postProcessBeforeInitialization(Object bean, String beanName) {
				if ("omopDataSource".equals(beanName)) {
					String expected = TestContainerConfig.ORACLE.getJdbcUrl();
					String actual = bean instanceof HikariDataSource hikari ? hikari.getJdbcUrl() : null;
					if (!expected.equals(actual)) {
						throw new IllegalStateException("E2E tests must use the synthetic OMOP container ("
								+ expected + "), but omopDataSource is " + bean.getClass().getName() + " at "
								+ actual);
					}
					String searchRoot = environment.getProperty("search.backend-directory-root", "");
					if (!Path.of(searchRoot).startsWith(SEARCH_INDEX_PARENT)) {
						throw new IllegalStateException("E2E tests must index under " + SEARCH_INDEX_PARENT
								+ ", but search.backend-directory-root is '" + searchRoot + "'");
					}
				}
				return bean;
			}

		};
	}

}
