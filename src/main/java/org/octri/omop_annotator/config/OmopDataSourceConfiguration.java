package org.octri.omop_annotator.config;

import java.util.Map;

import javax.sql.DataSource;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.boot.jpa.EntityManagerFactoryBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.annotation.PersistenceExceptionTranslationPostProcessor;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.util.StringUtils;

/**
 * Configuration for the data source that stores OMOP domain entities.
 */
@Configuration
@EnableJpaRepositories(basePackages = "org.octri.omop_annotator.repository.omop", entityManagerFactoryRef = "omopEntityManagerFactory", transactionManagerRef = "omopTransactionManager")
@EnableTransactionManagement
public class OmopDataSourceConfiguration {

	private static final Log log = LogFactory.getLog(OmopDataSourceConfiguration.class);

	public static final String OMOP_DOMAIN_PACKAGE = "org.octri.omop_annotator.domain.omop";

	@Autowired
	private SearchConfig searchConfig;

	@Bean(name = "omopDataSourceProperties")
	@ConfigurationProperties(prefix = "omop.datasource")
	public DataSourceProperties omopDataSourceProperties() {
		return new DataSourceProperties();
	}

	@Bean(name = "omopDataSource")
	public DataSource omopDataSource() {
		log.info("Creating OMOP data source");
		DataSourceProperties dataSourceProps = omopDataSourceProperties();
		requireSetting("omop.datasource.url", dataSourceProps.getUrl());
		requireSetting("omop.datasource.driver-class-name", dataSourceProps.getDriverClassName());
		requireSetting("omop.datasource.username", dataSourceProps.getUsername());
		requireSetting("omop.datasource.password", dataSourceProps.getPassword());
		return DataSourceBuilder
				.create()
				.driverClassName(dataSourceProps.getDriverClassName())
				.url(dataSourceProps.getUrl())
				.username(dataSourceProps.getUsername())
				.password(dataSourceProps.getPassword())
				.build();
	}

	/**
	 * Without these, startup fails with obscure driver or login errors. The dialect stays optional: Hibernate detects
	 * it when it can connect.
	 */
	private static void requireSetting(String name, String value) {
		if (!StringUtils.hasText(value)) {
			String envName = name.replace("-", "").replace('.', '_').toUpperCase();
			throw new IllegalStateException(name + " is not set. Put it in src/main/resources/dev.properties and run "
					+ "with profile 'local', or set " + envName + ". Note that mvn spring-boot:run doesn't read .env.");
		}
	}

	@Bean
	@ConfigurationProperties(prefix = "omop.hibernate")
	public HibernateProperties omopHibernateProperties() {
		return new HibernateProperties();
	}

	@Bean(name = "omopEntityManagerFactory")
	public LocalContainerEntityManagerFactoryBean omopEntityManagerFactory(EntityManagerFactoryBuilder builder) {
		log.info("Creating OMOP entity manager");
		LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
		factory.setDataSource(omopDataSource());
		factory.setPackagesToScan(OMOP_DOMAIN_PACKAGE);

		HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
		HibernateProperties hibernateProps = omopHibernateProperties();
		log.debug(hibernateProps);
		factory.setJpaVendorAdapter(vendorAdapter);

		Map<String, Object> jpaProperties = hibernateProps.toPropertyMap();

		// Add Search properties
		jpaProperties.putAll(searchConfig.toPropertyMap());

		factory.setJpaPropertyMap(jpaProperties);

		return factory;
	}

	@Bean(name = "omopTransactionManager")
	public PlatformTransactionManager omopTransactionManager(
			final @Qualifier("omopEntityManagerFactory") LocalContainerEntityManagerFactoryBean omopEntityManagerFactory) {
		log.info("Creating OMOP transaction manager");
		return new JpaTransactionManager(omopEntityManagerFactory.getObject());
	}

	@Bean
	public PersistenceExceptionTranslationPostProcessor exceptionTranslation() {
		return new PersistenceExceptionTranslationPostProcessor();
	}
}
