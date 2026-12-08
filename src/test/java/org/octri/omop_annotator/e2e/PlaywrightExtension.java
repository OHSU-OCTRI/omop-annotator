package org.octri.omop_annotator.e2e;

import java.nio.file.Path;

import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.springframework.core.env.Environment;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.Tracing;

/**
 * JUnit extension that manages Playwright for end-to-end tests.
 * <ul>
 * <li>One {@link Playwright} instance and {@link Browser} are shared by the whole test run.</li>
 * <li>Each test gets its own {@link Page} in a fresh browser context, created lazily when a test (or
 * {@code @BeforeEach} method) asks for one, so other extensions can adjust {@link #pageOptions(ExtensionContext)}
 * in their {@code beforeEach} callbacks first. Use {@link Page#context()} to reach the browser context.</li>
 * <li>Every page records a trace. When a test fails, the trace and a full-page screenshot are saved under
 * {@code e2e.output-dir}; view traces with Playwright's {@code show-trace} command.</li>
 * </ul>
 * Everything is stored in JUnit's extension store, which closes it when its scope (the test or the run) ends.
 * <p>
 * Settings are read from a system property (e.g. {@code -De2e.headless=false}) or, failing that, from the matching
 * environment variable (e.g. {@code E2E_HEADLESS=false}):
 * <ul>
 * <li>{@code e2e.browser} - chromium (default), firefox, or webkit</li>
 * <li>{@code e2e.headless} - whether to hide the browser window (default true)</li>
 * <li>{@code e2e.slow-mo} - milliseconds to pause between Playwright operations (default 0)</li>
 * <li>{@code e2e.output-dir} - where traces and screenshots are written (default target/playwright-java)</li>
 * </ul>
 */
public class PlaywrightExtension implements AfterEachCallback, ParameterResolver {

	private static final Namespace NAMESPACE = Namespace.create(PlaywrightExtension.class);

	// ---------------------------------------------------------------------------------------------------------------
	// JUnit callbacks: hand each test its page, and keep the evidence when it fails
	// ---------------------------------------------------------------------------------------------------------------

	@Override
	public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
		return parameterContext.getParameter().getType() == Page.class;
	}

	@Override
	public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
		return page(extensionContext);
	}

	/**
	 * Saves a screenshot and trace when the test failed. The page (and its browser context) is closed by the store
	 * afterwards, discarding the trace of passing tests.
	 */
	@Override
	public void afterEach(ExtensionContext context) {
		Page page = context.getStore(NAMESPACE).get(Page.class, Page.class);
		if (page == null || context.getExecutionException().isEmpty()) {
			return;
		}
		Path dir = Path.of(setting("e2e.output-dir", "target/playwright-java"))
				.resolve(safeName(context.getRequiredTestClass().getName()));
		String name = safeName(context.getDisplayName());
		page.screenshot(new Page.ScreenshotOptions().setPath(dir.resolve(name + ".png")).setFullPage(true));
		page.context().tracing().stop(new Tracing.StopOptions().setPath(dir.resolve(name + "-trace.zip")));
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Per test: one page in its own browser context, closed by the test's store
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * The current test's page, created on first use in its own browser context (closed along with the page) with a
	 * tracing session.
	 */
	private static Page page(ExtensionContext context) {
		return context.getStore(NAMESPACE).computeIfAbsent(Page.class, key -> {
			Page page = browser(context).newPage(pageOptions(context));
			page.context().tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true));
			return page;
		}, Page.class);
	}

	/**
	 * Returns the options used to create the current test's page (and the browser context it owns). Extensions may
	 * modify them in a {@code beforeEach} callback, before the test's page is created.
	 *
	 * @param context
	 *            the current test's extension context
	 * @return mutable page options for this test
	 */
	public static Browser.NewPageOptions pageOptions(ExtensionContext context) {
		return context.getStore(NAMESPACE).computeIfAbsent(Browser.NewPageOptions.class,
				key -> new Browser.NewPageOptions().setBaseURL(baseUrl(context)), Browser.NewPageOptions.class);
	}

	/**
	 * Returns the base URL of the Spring Boot test server (port and context path), always ending in "/".
	 *
	 * @param context
	 *            an extension context belonging to a {@code @SpringBootTest} class
	 * @return the base URL
	 */
	public static String baseUrl(ExtensionContext context) {
		Environment environment = SpringExtension.getApplicationContext(context).getEnvironment();
		String port = environment.getProperty("local.server.port");
		if (port == null) {
			throw new IllegalStateException(
					"No running server found. Use @SpringBootTest(webEnvironment = RANDOM_PORT or DEFINED_PORT).");
		}
		return "http://localhost:" + port + environment.getProperty("server.servlet.context-path", "") + "/";
	}

	// ---------------------------------------------------------------------------------------------------------------
	// Per run: Playwright and one browser, closed by the root store when the run ends
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Returns the browser shared by the whole test run, launching it on first use.
	 *
	 * @param context
	 *            any extension context
	 * @return the shared browser
	 */
	public static Browser browser(ExtensionContext context) {
		return context.getRoot().getStore(NAMESPACE)
				.computeIfAbsent(SharedBrowser.class, key -> SharedBrowser.launch(), SharedBrowser.class)
				.browser();
	}

	/**
	 * Playwright and the browser it launched, stored together so the store closes Playwright (which closes the
	 * browser) as a single resource at the end of the run.
	 */
	private record SharedBrowser(Playwright playwright, Browser browser) implements AutoCloseable {

		static SharedBrowser launch() {
			Playwright playwright = Playwright.create();
			BrowserType type = switch (setting("e2e.browser", "chromium")) {
				case "firefox" -> playwright.firefox();
				case "webkit" -> playwright.webkit();
				default -> playwright.chromium();
			};
			return new SharedBrowser(playwright, type.launch(new BrowserType.LaunchOptions()
					.setHeadless(Boolean.parseBoolean(setting("e2e.headless", "true")))
					.setSlowMo(Double.parseDouble(setting("e2e.slow-mo", "0")))));
		}

		@Override
		public void close() {
			playwright.close();
		}

	}

	// ---------------------------------------------------------------------------------------------------------------
	// Helpers
	// ---------------------------------------------------------------------------------------------------------------

	/**
	 * Reads a system property, then the matching environment variable (upper case, with {@code .} and {@code -}
	 * replaced by {@code _}), falling back to a default when neither is set or both are blank.
	 */
	private static String setting(String key, String defaultValue) {
		String value = System.getProperty(key);
		if (value == null || value.isBlank()) {
			value = System.getenv(key.toUpperCase().replaceAll("[.-]", "_"));
		}
		return value == null || value.isBlank() ? defaultValue : value;
	}

	/** Makes a class or test display name safe to use as a file name. */
	private static String safeName(String name) {
		return name.replaceAll("[^A-Za-z0-9._-]+", "_");
	}

}
