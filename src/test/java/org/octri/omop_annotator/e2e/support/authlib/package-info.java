/**
 * End-to-end test support for applications that use {@code authentication_lib}. Candidate for a test-support
 * module of authentication_lib.
 * <p>
 * Everything here depends only on authlib's database schema, login form, and configuration properties, plus
 * OMOP Annotator's {@link org.octri.omop_annotator.e2e.PlaywrightExtension}.
 * <ul>
 * <li>{@link org.octri.omop_annotator.e2e.support.authlib.TestAccountSession} - seeds an account with the given
 * role and logs in once per run and role, then starts every test in the class with that session. Requires
 * table-based login to be enabled in the test application context.</li>
 * <li>{@link org.octri.omop_annotator.e2e.support.authlib.TestAccountSeeder} - creates a table-based test account
 * in a fresh test database using authlib's services.</li>
 * </ul>
 */
package org.octri.omop_annotator.e2e.support.authlib;
