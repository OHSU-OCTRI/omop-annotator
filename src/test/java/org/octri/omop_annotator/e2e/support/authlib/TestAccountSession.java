package org.octri.omop_annotator.e2e.support.authlib;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.extension.ExtendWith;
import org.octri.authentication.server.security.SecurityHelper.Role;

/**
 * Starts each test logged in as a test account with the given role ({@link TestAccount#buildWithRole(String)}).
 * Test methods can declare a {@link TestAccount} parameter to get the account.
 * <p>
 * Requires {@code @OctriE2eTest} in the test application context.
 */
@Target({ ElementType.TYPE, ElementType.ANNOTATION_TYPE })
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ExtendWith(TestAccountSessionExtension.class)
public @interface TestAccountSession {

	/**
	 * @return the role to give the test account
	 */
	Role value();

}
