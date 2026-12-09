package org.octri.omop_annotator.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

import java.util.regex.Pattern;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.microsoft.playwright.Page;

/**
 * No {@code @TestAccountSession}, so each test starts logged out.
 */
class UnauthenticatedAccessIT extends AbstractE2eTest {

	@ParameterizedTest
	@ValueSource(strings = { "judge/pool/1/topic/1", "admin/dashboard", "data/api/person/summary/1" })
	void redirectsToTheLoginPage(String path, Page page) {
		page.navigate(path);

		assertThat(page).hasURL(Pattern.compile("/login"));
		assertThat(page.locator("#username")).isVisible();
		assertThat(page.locator("#admin_menu")).hasCount(0);
	}

}
