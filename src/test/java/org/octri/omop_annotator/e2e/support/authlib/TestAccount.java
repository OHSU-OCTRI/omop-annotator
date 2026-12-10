package org.octri.omop_annotator.e2e.support.authlib;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * A table-based account used by end-to-end tests.
 *
 * @param username
 *            login name
 * @param email
 *            email address (must be unique in the user table)
 * @param password
 *            plain-text password
 * @param role
 *            authlib role name, e.g. {@code ROLE_ADMIN}
 */
public record TestAccount(String username, String email, String password, String role) {

	/**
	 * A service account for the role with a random password, named after the role (e.g. {@code e2e-admin} for
	 * {@code ROLE_ADMIN}) so accounts for different roles can coexist in one database. The test database is created
	 * fresh for each run, so nothing needs to know the password ahead of time.
	 *
	 * @param role
	 *            authlib role name, e.g. {@code ROLE_ADMIN}
	 * @return the test account
	 * @throws IllegalArgumentException
	 *             if {@code role} is null or does not start with {@code ROLE_}
	 */
	public static TestAccount buildWithRole(String role) {
		if (role == null || !role.matches("^ROLE_\\w+$")) {
			throw new IllegalArgumentException("Role must have the format ROLE_<NAME>, but was: " + role);
		}
		String username = "e2e-" + role.replaceFirst("^ROLE_", "").toLowerCase().replace('_', '-');
		return new TestAccount(username, username + "@example.org", randomPassword(), role);
	}

	private static String randomPassword() {
		byte[] bytes = new byte[24];
		new SecureRandom().nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	@Override
	public String toString() {
		return "TestAccount[username=" + username + ", role=" + role + "]";
	}

}
