package net.officefloor.cloud.check;

import java.awt.Desktop;
import java.io.BufferedReader;
import java.io.Console;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import net.officefloor.cloud.awsemulator.AwsEmulatorExtension;
import net.officefloor.cloud.database.test.LocalDatabaseExtension;
import net.officefloor.cloud.ses.test.EmailExtension;

/**
 * <p>
 * Runs the check application locally against AWS Emulator, for a person to
 * use in their browser, until they stop it.
 * <p>
 * The password of the user is taken from <code>CHECK_PASSWORD</code>, or asked
 * for. It is never shown or logged.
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

	/**
	 * Shortest password Cognito accepts, as OfficeCloud sets up the user pool.
	 */
	private static final int MIN_PASSWORD_LENGTH = 12;

	public static void main(String... args) throws Exception {

		// The password, before anything starts
		String password = password();
		int port = Integer.parseInt(System.getProperty(PORT_PROPERTY, String.valueOf(DEFAULT_PORT)));

		// Start what the application uses, as the tests do
		AwsEmulatorExtension emulator = new AwsEmulatorExtension();
		LocalDatabaseExtension database = new LocalDatabaseExtension(emulator);
		EmailExtension email = new EmailExtension(emulator, LocalApplication.DOMAIN);
		emulator.beforeAll(null);
		database.beforeAll(null);
		email.beforeAll(null);
		LocalApplication application = new LocalApplication(emulator, password, port);

		// Stop everything once, on Enter or Ctrl+C
		AtomicBoolean isStopped = new AtomicBoolean(false);
		Runnable stop = () -> {
			if (!isStopped.compareAndSet(false, true)) {
				return;
			}
			System.out.println("Stopping");
			for (AutoCloseable close : new AutoCloseable[] { application, () -> email.afterAll(null),
					() -> database.afterAll(null), () -> emulator.afterAll(null) }) {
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
		System.out.println("Sign in as " + LocalApplication.USERNAME + " with the password you gave.");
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
	 * Obtains the password of the user, from the environment or by asking.
	 */
	private static String password() {
		String password = System.getenv("CHECK_PASSWORD");
		if ((password == null) || password.isEmpty()) {
			Console console = System.console();
			if (console == null) {
				throw new IllegalStateException("Set CHECK_PASSWORD to the password to sign in with");
			}
			char[] entered = console.readPassword("Password to sign in with (at least %d characters): ",
					MIN_PASSWORD_LENGTH);
			password = (entered == null) ? "" : new String(entered);
		}
		if (password.length() < MIN_PASSWORD_LENGTH) {
			throw new IllegalStateException("Password must be at least " + MIN_PASSWORD_LENGTH + " characters");
		}
		return password;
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
