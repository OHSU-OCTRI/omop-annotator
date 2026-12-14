package org.octri.omop_annotator.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.regex.Pattern;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.octri.authentication.server.security.SecurityHelper.Role;
import org.octri.omop_annotator.e2e.support.authlib.TestAccountSession;

import com.microsoft.playwright.Page;

/**
 * Proof-of-concept page security checks, without seed data.
 */
@TestAccountSession(Role.ROLE_ADMIN)
class PageSecurityIT extends AbstractE2eTest {

	@ParameterizedTest
	@ValueSource(strings = { "judge/pool/1/topic/1", "admin/dashboard", "data/api/person/summary/1" })
	void redirectsToTheLoginPage(String path, Page page) {
		// Log out in the browser only: a server-side logout would end the admin session that
		// TestAccountSessionExtension shares with other tests.
		page.context().clearCookies();

		page.navigate(path);

		assertThat(page).hasURL(Pattern.compile("/login"));
		assertThat(page.locator("#username")).isVisible();
		assertThat(page.locator("#admin_menu")).hasCount(0);
	}

	@ParameterizedTest
	@ValueSource(strings = { "admin/dashboard", "admin/search_indexing/", "admin/user/list" })
	void adminCanOpenAdminPages(String path, Page page) {
		var response = page.navigate(path);

		assertEquals(200, response.status());
		assertThat(page).hasURL(Pattern.compile("/" + path + "$"));
		assertThat(page.locator("#admin_menu")).isVisible();
		assertThat(page.locator(".alert-danger")).hasCount(0);
	}

	/**
	 * Spring Data REST must stay off (OA-207): it served OMOP entities here, unaudited, and accepted writes.
	 */
	@ParameterizedTest
	@ValueSource(strings = { "api/person", "api/note" })
	void springDataRestIsOff(String path, Page page) {
		var response = page.navigate(path);

		assertEquals(404, response.status());
	}

}
