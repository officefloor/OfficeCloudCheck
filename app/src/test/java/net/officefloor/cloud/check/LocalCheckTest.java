package net.officefloor.cloud.check;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.cloud.awsemulator.AwsEmulatorExtension;
import net.officefloor.cloud.awsemulator.UsesAwsEmulatorTest;
import net.officefloor.cloud.database.test.LocalDatabaseExtension;
import net.officefloor.cloud.ses.test.EmailExtension;
import net.officefloor.cloud.ses.test.ReceivedEmail;

/**
 * Checks the application locally against AWS Emulator, with the same
 * Playwright tests that check it in AWS.
 *
 * @author Daniel Sagenschneider
 */
public class LocalCheckTest {

	@RegisterExtension
	@Order(1)
	static final AwsEmulatorExtension emulator = new AwsEmulatorExtension();

	@RegisterExtension
	@Order(2)
	static final LocalDatabaseExtension database = new LocalDatabaseExtension(emulator);

	@RegisterExtension
	@Order(3)
	static final EmailExtension email = new EmailExtension(emulator, LocalApplication.DOMAIN);

	@UsesAwsEmulatorTest
	public void playwright() throws Exception {
		String password = generatePassword();
		String emailTo = "someone@" + LocalApplication.DOMAIN;
		try (LocalApplication application = new LocalApplication(emulator, password, 0)) {

			// The same Playwright tests as in AWS
			LocalApplication.npm(LocalApplication.root().resolve("e2e"),
					Map.of("CHECK_BASE_URL", application.getUrl().toString(), "CHECK_LOCAL", "true", "CHECK_USERNAME",
							LocalApplication.USERNAME, "CHECK_PASSWORD", password, "CHECK_EMAIL_TO", emailTo),
					"test");

			// The email arrived
			List<ReceivedEmail> inbox = email.waitForInbox(emailTo, 1);
			assertEquals(1, inbox.size(), "Email received");
		}
	}

	/**
	 * Generates a password for this run only. It is never logged.
	 *
	 * @return Password.
	 */
	static String generatePassword() {
		byte[] random = new byte[18];
		new SecureRandom().nextBytes(random);
		return "Ck1-" + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
	}

}
