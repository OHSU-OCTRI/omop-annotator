package org.octri.omop_annotator.e2e;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;

/**
 * Unit test, so {@code mvn test} catches it: an e2e class that doesn't extend {@link AbstractE2eTest} would start a
 * second context without the container properties or guards.
 */
class E2eClassesTest {

	@Test
	void everyItExtendsAbstractE2eTest() throws ClassNotFoundException {
		var scanner = new ClassPathScanningCandidateComponentProvider(false);
		scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile(".*IT")));
		List<Class<?>> classes = new ArrayList<>();
		for (BeanDefinition candidate : scanner.findCandidateComponents(getClass().getPackageName())) {
			classes.add(Class.forName(candidate.getBeanClassName()));
		}

		assertThat(classes).isNotEmpty()
				.allSatisfy(type -> assertThat(AbstractE2eTest.class).isAssignableFrom(type));
	}

}
