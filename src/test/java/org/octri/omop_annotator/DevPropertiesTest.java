package org.octri.omop_annotator;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

/**
 * {@code src/main/resources/dev.properties} may hold real credentials: it must load only under profile
 * {@code local}, and never reach the classpath (so neither the jar nor tests).
 */
class DevPropertiesTest {

	/** Fails only where the file exists, i.e. on a developer's machine, if pom.xml stops excluding it. */
	@Test
	void devPropertiesIsNotOnTheClasspath() {
		assertThat(getClass().getResource("/dev.properties")).isNull();
	}

	@Test
	void onlyTheLocalProfileImportsIt() throws IOException {
		assertThat(load("application.properties").getProperty("spring.config.import")).isNull();
		assertThat(load("application-local.properties").getProperty("spring.config.import"))
				.isEqualTo("optional:file:./src/main/resources/dev.properties");
	}

	private static Properties load(String name) throws IOException {
		var properties = new Properties();
		try (var in = new ClassPathResource(name).getInputStream()) {
			properties.load(in);
		}
		return properties;
	}

}
