package org.octri.omop_annotator.e2e.support;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;

import org.octri.omop_annotator.TestContainerConfig;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;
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

	/** The only key allowed in the committed {@code src/test/resources/dev.properties} shadow. */
	public static final String DEV_PROPERTIES_MARKER = "e2e.dev-properties-shadow";

	/**
	 * Runs before any bean is created. Checks the classpath resource as well as the property source, so it doesn't
	 * rely on Boot's property source names alone.
	 */
	@Bean
	public static BeanFactoryPostProcessor devPropertiesGuard() {
		return beanFactory -> {
			var shadow = new ClassPathResource("dev.properties");
			try {
				Set<String> keys = PropertiesLoaderUtils.loadProperties(shadow).stringPropertyNames();
				requireOnlyMarker(keys, shadow.getURL().toString());
			} catch (IOException e) {
				throw new IllegalStateException("E2E tests need the committed dev.properties shadow in "
						+ "src/test/resources (see .gitignore)", e);
			}
			beanFactory.getBean(ConfigurableEnvironment.class).getPropertySources().stream()
					.filter(source -> source.getName().contains("dev.properties"))
					.forEach(source -> requireOnlyMarker(
							source instanceof EnumerablePropertySource<?> enumerable
									? Set.of(enumerable.getPropertyNames())
									: Set.of(),
							source.getName()));
		};
	}

	private static void requireOnlyMarker(Set<String> keys, String where) {
		if (!keys.equals(Set.of(DEV_PROPERTIES_MARKER))) {
			throw new IllegalStateException("E2E tests must load only the committed dev.properties shadow, but "
					+ where + " has keys " + keys);
		}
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
