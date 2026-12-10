package org.octri.omop_annotator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.octri.omop_annotator.e2e.support.MockOmopDataSourceConfig;
import org.octri.omop_annotator.repository.omop.PersonRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.ConfigurableEnvironment;
import org.testcontainers.oracle.OracleContainer;

/**
 * Starting at all proves the CDM schema passes Hibernate validation on Oracle.
 */
class ContextStartIT extends AbstractE2eTest {

	@Autowired
	private ConfigurableEnvironment environment;

	@Autowired
	private OracleContainer oracle;

	@Autowired
	private PersonRepository personRepository;

	@Test
	void devPropertiesIsNotLoaded() {
		assertThat(environment.matchesProfiles(MockOmopDataSourceConfig.LOCAL_PROFILE)).isFalse();
		assertThat(environment.getPropertySources().stream().map(source -> source.getName()))
				.noneMatch(name -> name.contains("dev.properties"));
	}

	@Test
	void omopDataSourceIsTheOracleContainer() {
		assertThat(environment.getProperty("omop.datasource.url")).isEqualTo(oracle.getJdbcUrl());
	}

	@Test
	void searchIndexIsUnderTarget() {
		assertThat(Path.of(environment.getProperty("search.backend-directory-root")))
				.startsWith(MockOmopDataSourceConfig.SEARCH_INDEX_PARENT);
	}

	@Test
	void omopTablesStartEmpty() {
		assertThat(personRepository.count()).isZero();
	}

}
