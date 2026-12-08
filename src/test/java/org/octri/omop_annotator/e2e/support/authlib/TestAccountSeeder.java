package org.octri.omop_annotator.e2e.support.authlib;

import java.util.List;

import org.octri.authentication.server.security.entity.AuthenticationMethod;
import org.octri.authentication.server.security.entity.User;
import org.octri.authentication.server.security.exception.UserManagementException;
import org.octri.authentication.server.security.service.UserRoleService;
import org.octri.authentication.server.security.service.UserService;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Creates a table-based test account using authlib's services. Assumes a fresh test database (e.g. a
 * Testcontainer) where the account doesn't exist yet.
 * <p>
 * The role lookup and user save run in a single transaction so the looked-up {@code UserRole} stays managed when
 * the new {@code User} is persisted; otherwise the persist cascades to a detached role and Hibernate rejects it.
 */
public class TestAccountSeeder {

	private final UserService userService;

	private final UserRoleService userRoleService;

	private final TransactionTemplate transactionTemplate;

	/**
	 * @param userService
	 *            authlib's user service
	 * @param userRoleService
	 *            authlib's user role service
	 * @param transactionManager
	 *            the application's transaction manager
	 */
	public TestAccountSeeder(UserService userService, UserRoleService userRoleService,
			PlatformTransactionManager transactionManager) {
		this.userService = userService;
		this.userRoleService = userRoleService;
		this.transactionTemplate = new TransactionTemplate(transactionManager);
	}

	/**
	 * Creates the account with its role.
	 *
	 * @param account
	 *            the account to seed
	 */
	public void seed(TestAccount account) {
		var user = new User();
		user.setAuthenticationMethod(AuthenticationMethod.TABLE_BASED);
		user.setUsername(account.username());
		user.setEmail(account.email());
		user.setFirstName("E2E");
		user.setLastName("Test");
		user.setInstitution("OHSU");
		userService.setEncodedPassword(user, account.password());
		transactionTemplate.executeWithoutResult(status -> {
			user.setUserRoles(List.of(userRoleService.findByRoleName(account.role())));
			try {
				userService.save(user);
			} catch (UserManagementException e) {
				throw new IllegalStateException("Failed to seed test account " + account.username(), e);
			}
		});
	}

}
