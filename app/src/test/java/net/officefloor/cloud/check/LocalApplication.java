package net.officefloor.cloud.check;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import net.officefloor.cloud.authentication.CognitoUserPoolDeployment;
import net.officefloor.cloud.awsemulator.AbstractAwsEmulatorConnectJunit;
import net.officefloor.cloud.awsemulator.lambda.FunctionInvoker;
import net.officefloor.cloud.awsemulator.lambda.LocalFunctionUrl;
import net.officefloor.cloud.lambda.OfficeCloudLambda;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.AttributeType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.MessageActionType;

/**
 * <p>
 * The check application running locally against AWS Emulator, with the front
 * end and the function on one origin, as CloudFront serves them.
 * <p>
 * Start the emulator, the local database and email first. The function runs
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
	 * @param password Password of the user to make. Never logged.
	 * @param port     Port of the application, or <code>0</code> for any.
	 * @throws Exception If fails to start.
	 */
	public LocalApplication(AbstractAwsEmulatorConnectJunit emulator, String password, int port) throws Exception {
		Path root = root();

		// Build the front end, with its definition
		npm(root.resolve("web"), Map.of(), "run", "build");
		if (!Files.isRegularFile(root.resolve("web/dist/.officecloud/component.json"))) {
			throw new IllegalStateException("Front end did not describe its infrastructure");
		}

		// Open the application, which deploys what it describes to the emulator
		System.setProperty(CheckApplication.EMAIL_FROM, "check@" + DOMAIN);
		System.setProperty(CheckApplication.EMAIL_ROUTE53, "true");
		OfficeCloudLambda.open();
		try {

			// The user to sign in as
			String userPoolId = emulator.getDeployment().getSetting(
					CognitoUserPoolDeployment.userPoolIdSetting(CognitoUserPoolDeployment.DEFAULT_USER_POOL));
			try (CognitoIdentityProviderClient cognito = emulator.client(CognitoIdentityProviderClient.builder())) {
				cognito.adminCreateUser((request) -> request.userPoolId(userPoolId).username(USERNAME)
						.messageAction(MessageActionType.SUPPRESS)
						.userAttributes(AttributeType.builder().name("email").value(USERNAME + "@" + DOMAIN).build(),
								AttributeType.builder().name("email_verified").value("true").build()));
				cognito.adminSetUserPassword((request) -> request.userPoolId(userPoolId).username(USERNAME)
						.password(password).permanent(true));
			}

			// Front end and function on one origin, as CloudFront serves them
			FunctionInvoker function = (event) -> {
				ByteArrayOutputStream response = new ByteArrayOutputStream();
				new OfficeCloudLambda().handleRequest(
						new ByteArrayInputStream(event.getBytes(StandardCharsets.UTF_8)), response);
				return response.toString(StandardCharsets.UTF_8);
			};
			this.frontDoor = new LocalFunctionUrl(new LocalFunctionUrl.Configuration(function)
					.frontEnd(root.resolve("web/dist"), "/api/", "/auth/").port(port));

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
	 * Runs npm in a folder, installing its packages first when missing.
	 *
	 * @param folder      Folder.
	 * @param environment Extra environment variables.
	 * @param arguments   Arguments to npm.
	 * @throws Exception If npm fails.
	 */
	public static void npm(Path folder, Map<String, String> environment, String... arguments) throws Exception {
		if (!Files.isDirectory(folder.resolve("node_modules"))) {
			run(folder, Map.of(), "npm", "install", "--no-audit", "--no-fund");
		}
		String[] command = new String[arguments.length + 1];
		command[0] = "npm";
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
