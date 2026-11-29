package net.officefloor.cloud.check;

import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import net.officefloor.cloud.authentication.test.CognitoExtension;
import net.officefloor.cloud.awsemulator.AwsEmulatorExtension;
import net.officefloor.cloud.database.test.LocalDatabaseExtension;
import net.officefloor.cloud.secrets.test.SecretsExtension;
import net.officefloor.cloud.ses.test.EmailExtension;

/**
 * <p>
 * Runs the check application locally against AWS Emulator, for a person to
 * use in their browser, until they stop it.
 * <p>
 * The user's password is known, as it is only ever used locally.
 *
 * @author Daniel Sagenschneider
 */
public class RunLocal {

	/**
	 * System property of the port. Defaults to {@link #DEFAULT_PORT}.
	 */
	public static final String PORT_PROPERTY = "check.port";

	/**
	 * Port the application is at, so a bookmark keeps working.
	 */
	public static final int DEFAULT_PORT = 8443;

	/**
	 * System property of whether to open the default browser. Defaults to
	 * <code>true</code>.
	 */
	public static final String OPEN_PROPERTY = "check.open";

	public static void main(String... args) throws Exception {

		int port = Integer.parseInt(System.getProperty(PORT_PROPERTY, String.valueOf(DEFAULT_PORT)));

		// Start what the application uses, as the tests do
		AwsEmulatorExtension emulator = new AwsEmulatorExtension();
		SecretsExtension secrets = new SecretsExtension(emulator);
		LocalDatabaseExtension database = new LocalDatabaseExtension(emulator);
		EmailExtension email = new EmailExtension(emulator, LocalApplication.DOMAIN);
		CognitoExtension cognito = LocalApplication.cognito(emulator, secrets, port);
		emulator.beforeAll(null);
		secrets.beforeAll(null);
		database.beforeAll(null);
		email.beforeAll(null);
		cognito.beforeAll(null);
		LocalApplication application = new LocalApplication(emulator, cognito, port);

		// Stop everything once, on Enter or Ctrl+C
		AtomicBoolean isStopped = new AtomicBoolean(false);
		Runnable stop = () -> {
			if (!isStopped.compareAndSet(false, true)) {
				return;
			}
			System.out.println("Stopping");
			for (AutoCloseable close : new AutoCloseable[] { application, () -> cognito.afterAll(null),
					() -> email.afterAll(null), () -> database.afterAll(null), () -> secrets.afterAll(null),
					() -> emulator.afterAll(null) }) {
				try {
					close.close();
				} catch (Exception ex) {
					System.out.println("Failed to stop: " + ex.getMessage());
				}
			}
		};
		Runtime.getRuntime().addShutdownHook(new Thread(stop));

		// Tell the person where it is
		URI url = application.getUrl();
		System.out.println();
		System.out.println("OfficeCloud check is running at " + url);
		System.out.println("Sign in as " + LocalApplication.USERNAME + " with password " + LocalApplication.PASSWORD
				+ ", or through Google, Facebook, Apple or Amazon, stood in for locally.");
		System.out.println("Email to any address @" + LocalApplication.DOMAIN + " is kept in AWS Emulator.");
		System.out.println("The certificate is made for this run, so the browser asks to trust it.");
		System.out.println("Press Enter to stop.");
		if (Boolean.parseBoolean(System.getProperty(OPEN_PROPERTY, "true"))) {
			open(url);
		}

		// Wait until stopped
		new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
		stop.run();
	}

	/**
	 * Opens the address in the default browser, if there is one.
	 */
	private static void open(URI url) {
		try {
			String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
			if (os.contains("linux")) {
				new ProcessBuilder("xdg-open", url.toString()).start();
			} else if (os.contains("mac")) {
				new ProcessBuilder("open", url.toString()).start();
			} else if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
				Desktop.getDesktop().browse(url);
			} else {
				System.out.println("Open " + url + " in your browser.");
			}
		} catch (Exception ex) {
			System.out.println("Open " + url + " in your browser.");
		}
	}

}
