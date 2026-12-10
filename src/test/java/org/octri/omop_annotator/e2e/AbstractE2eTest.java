package org.octri.omop_annotator.e2e;

import org.octri.omop_annotator.TestContainerConfig;
import org.octri.omop_annotator.e2e.support.MockOmopDataSourceConfig;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Base class for every e2e {@code *IT}, so all share one context. Container properties must be set before the
 * context starts; see {@code docs/E2E-CONTAINER-PROPERTIES.md}.
 */
@OctriE2eTest
@MockOmopDataSource
public abstract class AbstractE2eTest {

	@DynamicPropertySource
	static void containerProperties(DynamicPropertyRegistry registry) {
		TestContainerConfig.start();
		TestContainerConfig.registerAppDataSource(registry);
		MockOmopDataSourceConfig.registerOmopDataSource(registry);
	}

}
