package org.octri.omop_annotator;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;

import org.junit.jupiter.api.Test;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

/**
 * A misplaced comment can stop Boot splitting the documents, making all of {@code application.properties}
 * profile-only.
 */
class ApplicationPropertiesTest {

	@Test
	void devPropertiesImportIsInItsOwnLocalProfileDocument() throws IOException {
		var documents = new PropertiesPropertySourceLoader()
				.load("application.properties", new ClassPathResource("application.properties"));

		assertThat(documents).hasSize(2);
		assertThat(documents.get(0).getProperty("app.displayName")).isEqualTo("OMOP Annotator");
		assertThat(documents.get(0).containsProperty("spring.config.import")).isFalse();
		assertThat(documents.get(1).getProperty("spring.config.activate.on-profile")).isEqualTo("local");
		assertThat(documents.get(1).getProperty("spring.config.import"))
				.isEqualTo("optional:file:./dev.properties");
	}

}
