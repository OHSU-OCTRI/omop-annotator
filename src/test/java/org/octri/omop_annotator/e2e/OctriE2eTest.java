package org.octri.omop_annotator.e2e;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.octri.omop_annotator.TestContainerConfig;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * OMOP Annotator end-to-end test: starts the application on a random port against a MySQL Testcontainer
 * ({@link TestContainerConfig}) with table-based login instead of LDAP, and provides Playwright pages via
 * {@link PlaywrightExtension}. Test methods can declare a {@link com.microsoft.playwright.Page} parameter. Add
 * {@code @TestAccountSession(Role.ROLE_ADMIN)} (or another role) to start tests logged in.
 * <p>
 * Every e2e class should use exactly this annotation so they share one cached application context (and one server
 * and database) for the whole run. The properties below apply to the test context only; nothing that ships in the
 * application changes.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestContainerConfig.class)
@TestPropertySource(properties = {
		"octri.authentication.enable-table-based=true",
		"octri.authentication.enable-ldap=false",
		// Required by authlib when table-based login is enabled
		"octri.authentication.account-message-email=octri-devops@ohsu.edu"
})
@Tag("e2e")
@ExtendWith(PlaywrightExtension.class)
public @interface OctriE2eTest {
}
