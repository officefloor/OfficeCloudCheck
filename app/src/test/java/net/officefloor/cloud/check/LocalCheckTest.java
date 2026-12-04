package net.officefloor.cloud.check;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.extension.RegisterExtension;

import net.officefloor.cloud.authentication.test.CognitoExtension;
import net.officefloor.cloud.awsemulator.AwsEmulatorExtension;
import net.officefloor.cloud.awsemulator.UsesAwsEmulatorTest;
import net.officefloor.cloud.database.test.LocalDatabaseExtension;
import net.officefloor.cloud.secrets.test.SecretsExtension;
import net.officefloor.cloud.ses.test.EmailExtension;
import net.officefloor.cloud.ses.test.ReceivedEmail;

/**
 * Checks the application locally against AWS Emulator, with the same
 * Playwright tests that check it in AWS.
 *
 * @author Daniel Sagenschneider
 */
public class LocalCheckTest {

	/**
	 * Port, apart from the one <code>run-local</code> uses, so both can run.
	 */
	private static final int PORT = 8444;

	@RegisterExtension
	@Order(1)
	static final AwsEmulatorExtension emulator = new AwsEmulatorExtension();

	@RegisterExtension
	@Order(2)
	static final SecretsExtension secrets = new SecretsExtension(emulator);

	@RegisterExtension
	@Order(3)
	static final LocalDatabaseExtension database = new LocalDatabaseExtension(emulator);

	@RegisterExtension
	@Order(4)
	static final EmailExtension email = new EmailExtension(emulator, LocalApplication.DOMAIN);

	@RegisterExtension
	@Order(5)
	static final CognitoExtension cognito = LocalApplication.cognito(emulator, secrets, PORT);

	@UsesAwsEmulatorTest
	public void playwright() throws Exception {
		String emailTo = "someone@" + LocalApplication.DOMAIN;
		try (LocalApplication application = new LocalApplication(emulator, cognito, PORT)) {

			// The same Playwright tests as in AWS
			LocalApplication.pnpm(LocalApplication.root().resolve("e2e"),
					Map.of("CHECK_BASE_URL", application.getUrl().toString(), "CHECK_LOCAL", "true", "CHECK_USERNAME",
							LocalApplication.USERNAME, "CHECK_PASSWORD", LocalApplication.PASSWORD, "CHECK_EMAIL_TO",
							emailTo),
					"test");

			// The email arrived
			List<ReceivedEmail> inbox = email.waitForInbox(emailTo, 1);
			assertEquals(1, inbox.size(), "Email received");
		}
	}

}
