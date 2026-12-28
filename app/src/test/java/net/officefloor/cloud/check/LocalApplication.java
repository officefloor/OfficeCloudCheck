package net.officefloor.cloud.check;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import net.officefloor.authentication.amazon.AmazonSignIn;
import net.officefloor.authentication.apple.AppleSignIn;
import net.officefloor.authentication.facebook.FacebookSignIn;
import net.officefloor.authentication.google.GoogleSignIn;
import net.officefloor.cloud.cognito.test.CognitoExtension;
import net.officefloor.cloud.awsemulator.AbstractAwsEmulatorConnectJunit;
import net.officefloor.cloud.awsemulator.lambda.FunctionInvoker;
import net.officefloor.cloud.awsemulator.lambda.LocalFunctionUrl;
import net.officefloor.cloud.lambda.OfficeCloudLambda;
import net.officefloor.cloud.secrets.test.SecretsExtension;

/**
 * <p>
 * The check application running locally against AWS Emulator, with the front
 * end and the function on one origin, as CloudFront serves them.
 * <p>
 * Start the emulator, secrets, the local database, email and Cognito first. The function runs
 * in this JVM, through the same handler as on Lambda.
 *
 * @author Daniel Sagenschneider
 */
public class LocalApplication implements AutoCloseable {

	/**
	 * Domain email is sent from and received at, locally.
	 */
	public static final String DOMAIN = "example.com";

	/**
	 * User made to sign in as.
	 */
	public static final String USERNAME = "check-user";

	/**
	 * Password of the user. Known, as it is only ever used locally.
	 */
	public static final String PASSWORD = "Local-Check-Passw0rd";

	/**
	 * Providers to sign in with, through the local stand in page.
	 */
	public static final String PROVIDERS = "google,facebook,apple,amazon";

	/**
	 * Path of the local stand in for Cognito's hosted sign in and the providers.
	 */
	public static final String SIGN_IN_PATH = "/.local/signin/";

	/**
	 * Obtains the origin of the application.
	 *
	 * @param port Port.
	 * @return Origin, such as <code>https://localhost:8443</code>.
	 */
	public static String origin(int port) {
		return "https://localhost:" + port;
	}

	/**
	 * Creates the {@link CognitoExtension}, with the user and the stand in sign in
	 * through the providers.
	 *
	 * @param emulator AWS Emulator.
	 * @param secrets  {@link SecretsExtension}.
	 * @param port     Port of the application.
	 * @return {@link CognitoExtension}.
	 */
	public static CognitoExtension cognito(AbstractAwsEmulatorConnectJunit emulator, SecretsExtension secrets,
			int port) {

		// Signing in with a password needs reCAPTCHA's keys, though nothing here is
		// asked for that checks it
		emulator.provideSecret("recaptcha.site_key", "local-site-key");
		emulator.provideSecret("recaptcha.secret_key", "local-secret-key");

		return new CognitoExtension(emulator, secrets).user(USERNAME, PASSWORD)
				.signInProvider(new GoogleSignIn(), new FacebookSignIn(), new AppleSignIn(), new AmazonSignIn())
				.callbackUrl(origin(port) + "/auth/callback")
				.signInPage(origin(port) + SIGN_IN_PATH + "oauth2/authorize");
	}

	/**
	 * Obtains the root folder of the repository.
	 *
	 * @return Root folder.
	 */
	public static Path root() {
		return Path.of(System.getProperty("officecloud.check.root", "..")).toAbsolutePath().normalize();
	}

	private final LocalFunctionUrl frontDoor;

	/**
	 * Starts the application.
	 *
	 * @param emulator AWS Emulator, already started.
	 * @param cognito  {@link CognitoExtension}, from {@link #cognito}, already set
	 *                 up with the emulator.
	 * @param port     Port of the application.
	 * @throws Exception If fails to start.
	 */
	public LocalApplication(AbstractAwsEmulatorConnectJunit emulator, CognitoExtension cognito, int port)
			throws Exception {
		Path root = root();

		// Build the front end, with its definition
		pnpm(root.resolve("web"), Map.of(), "run", "build");
		if (!Files.isRegularFile(root.resolve("web/dist/.officecloud/component.json"))) {
			throw new IllegalStateException("Front end did not describe its infrastructure");
		}

		// Open the application, which deploys what it describes to the emulator
		System.setProperty(CheckApplication.ORIGINS, origin(port));
		System.setProperty(CheckApplication.PROVIDERS, PROVIDERS);
		System.setProperty(CheckApplication.COGNITO_DOMAIN, cognito.getDomain());
		System.setProperty(CheckApplication.EMAIL_FROM, "check@" + DOMAIN);
		System.setProperty(CheckApplication.EMAIL_ROUTE53, "true");
		OfficeCloudLambda.open();
		try {

			// Front end and function on one origin, as CloudFront serves them
			FunctionInvoker function = (event) -> {
				ByteArrayOutputStream response = new ByteArrayOutputStream();
				new OfficeCloudLambda().handleRequest(
						new ByteArrayInputStream(event.getBytes(StandardCharsets.UTF_8)), response);
				return response.toString(StandardCharsets.UTF_8);
			};
			this.frontDoor = new LocalFunctionUrl(new LocalFunctionUrl.Configuration(function)
					.frontEnd(root.resolve("web/dist"), "/api/", "/auth/").route(SIGN_IN_PATH, cognito.getSignInPage())
					// The emulator's S3 refuses browsers from another site, so on this one
					.storage(emulator.getEndpoint(), emulator.getTrustManagers()).port(port));

		} catch (Exception ex) {
			OfficeCloudLambda.close();
			throw ex;
		}
	}

	/**
	 * Obtains the address of the application.
	 *
	 * @return Address, such as <code>https://localhost:8443</code>.
	 */
	public URI getUrl() {
		return this.frontDoor.getUrl();
	}

	@Override
	public void close() throws Exception {
		try {
			this.frontDoor.close();
		} finally {
			OfficeCloudLambda.close();
		}
	}

	/**
	 * Runs pnpm in a folder, installing its packages first when missing. pnpm
	 * rather than npm, as it runs no package's install scripts unless allowed, and
	 * installs exactly what its lock file names.
	 *
	 * @param folder      Folder.
	 * @param environment Extra environment variables.
	 * @param arguments   Arguments to pnpm.
	 * @throws Exception If pnpm fails.
	 */
	public static void pnpm(Path folder, Map<String, String> environment, String... arguments) throws Exception {
		if (!Files.isDirectory(folder.resolve("node_modules"))) {
			run(folder, Map.of(), "pnpm", "install", "--frozen-lockfile");
		}
		String[] command = new String[arguments.length + 1];
		command[0] = "pnpm";
		System.arraycopy(arguments, 0, command, 1, arguments.length);
		run(folder, environment, command);
	}

	private static void run(Path folder, Map<String, String> environment, String... command) throws Exception {

		// Output to a file, as a test runner may own this JVM's standard streams
		Path log = Files.createTempFile("officecloud-check-", ".log");
		try {
			ProcessBuilder builder = new ProcessBuilder(command).directory(folder.toFile()).redirectErrorStream(true)
					.redirectOutput(log.toFile());
			builder.environment().putAll(environment);
			int exit = builder.start().waitFor();
			System.out.println(Files.readString(log));
			if (exit != 0) {
				throw new IllegalStateException(String.join(" ", command) + " in " + folder.getFileName() + " failed");
			}
		} finally {
			Files.deleteIfExists(log);
		}
	}

}
