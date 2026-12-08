package org.octri.omop_annotator.e2e.support.authlib;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.platform.commons.support.AnnotationSupport;
import org.octri.authentication.server.security.SecurityHelper.Role;
import org.octri.authentication.server.security.service.UserRoleService;
import org.octri.authentication.server.security.service.UserService;
import org.octri.omop_annotator.e2e.PlaywrightExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.PlatformTransactionManager;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;

/**
 * Seeds a test account with the role from {@link TestAccountSession} and logs in once per application server (i.e.
 * per Spring test context, each with its own database) and role, then gives every test's browser context that
 * logged-in session.
 */
public class TestAccountSessionExtension implements BeforeEachCallback, ParameterResolver {

	private static final Namespace NAMESPACE = Namespace.create(TestAccountSessionExtension.class);

	private record Session(TestAccount account, String storageState) {
	}

	@Override
	public void beforeEach(ExtensionContext context) {
		PlaywrightExtension.pageOptions(context).setStorageState(session(context).storageState());
	}

	@Override
	public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
		return parameterContext.getParameter().getType() == TestAccount.class;
	}

	@Override
	public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
		return session(extensionContext).account();
	}

	private static Session session(ExtensionContext context) {
		String baseUrl = PlaywrightExtension.baseUrl(context);
		Role role = role(context);
		return context.getRoot().getStore(NAMESPACE).computeIfAbsent(baseUrl + "|" + role.name(),
				key -> createSession(context, baseUrl, role), Session.class);
	}

	private static Role role(ExtensionContext context) {
		Class<?> testClass = context.getRequiredTestClass();
		return AnnotationSupport.findAnnotation(testClass, TestAccountSession.class)
				.map(TestAccountSession::value)
				.orElseThrow(() -> new IllegalStateException(
						"No @" + TestAccountSession.class.getSimpleName() + " found on " + testClass.getName()));
	}

	private static Session createSession(ExtensionContext context, String baseUrl, Role role) {
		ApplicationContext application = SpringExtension.getApplicationContext(context);
		TestAccount account = TestAccount.buildWithRole(role.name());
		new TestAccountSeeder(application.getBean(UserService.class), application.getBean(UserRoleService.class),
				application.getBean(PlatformTransactionManager.class)).seed(account);

		Browser browser = PlaywrightExtension.browser(context);
		try (BrowserContext loginContext = browser.newContext(new Browser.NewContextOptions().setBaseURL(baseUrl))) {
			loginAs(loginContext, account.username(), account.password());
			return new Session(account, loginContext.storageState());
		}
	}

	private static void loginAs(BrowserContext loginContext, String username, String password) {
		var page = loginContext.newPage();
		page.navigate("login");
		page.locator("#username").fill(username);
		page.locator("#password").fill(password);
		page.locator("#password").press("Enter");
		try {
			page.waitForURL(url -> !url.contains("/login"), new Page.WaitForURLOptions().setTimeout(15_000));
		} catch (TimeoutError e) {
			throw new IllegalStateException("Login failed for '" + username + "'; still at " + page.url(), e);
		}
	}

}
