package net.officefloor.cloud.check;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

import net.officefloor.cloud.authentication.CognitoUserPoolDeployment;
import net.officefloor.cloud.cloudformation.CloudFormationTemplate;
import net.officefloor.build.deployer.AwsAccess;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cloudformation.CloudFormationClient;
import software.amazon.awssdk.services.cloudformation.model.Output;
import software.amazon.awssdk.services.cognitoidentityprovider.CognitoIdentityProviderClient;
import software.amazon.awssdk.services.cognitoidentityprovider.model.MessageActionType;
import software.amazon.awssdk.services.cognitoidentityprovider.model.UsernameExistsException;
import tools.jackson.databind.ObjectMapper;

/**
 * <p>
 * Checks the application deployed into AWS, with the same Playwright tests as
 * locally. Run by <code>aws-check</code> once it has deployed.
 * <p>
 * Makes the user to sign in as, with a password made for this run only, never
 * shown or logged, and waits for CloudFront and the function to answer.
 *
 * @author Daniel Sagenschneider
 */
public class AwsCheck {

	/**
	 * Name of the application, as in the build.
	 */
	public static final String APPLICATION = "officecloud-check";

	/**
	 * Longest to wait for CloudFront to serve the application.
	 */
	private static final Duration READY_TIMEOUT = Duration.ofMinutes(20);

	public static void main(String... args) throws Exception {
		String profile = required("CHECK_AWS_PROFILE");
		String email = required("CHECK_EMAIL");
		Path root = LocalApplication.root();

		// Where it was deployed
		Path deployed = root.resolve("app/target/officebuild/production/deployed.json");
		@SuppressWarnings("unchecked")
		Map<String, Object> details = new ObjectMapper().readValue(Files.readString(deployed), Map.class);
		String address = (String) details.get("Address");
		Region region = Region.of((String) details.get("Region"));
		System.out.println("Checking " + address);

		// The user, with a password for this run only
		AwsAccess access = AwsAccess.aws(profile);
		String userPoolId;
		try (CloudFormationClient cloudFormation = access.configure(CloudFormationClient.builder(), region).build()) {
			String output = CloudFormationTemplate.settingOutput(
					CognitoUserPoolDeployment.userPoolIdSetting(CognitoUserPoolDeployment.DEFAULT_USER_POOL));
			userPoolId = cloudFormation.describeStacks((request) -> request.stackName(APPLICATION)).stacks().get(0)
					.outputs().stream().filter((candidate) -> candidate.outputKey().equals(output)).map(Output::outputValue)
					.findFirst().orElseThrow(() -> new IllegalStateException("Stack gave no user pool"));
		}
		String password = generatePassword();
		try (CognitoIdentityProviderClient cognito = access.configure(CognitoIdentityProviderClient.builder(), region)
				.build()) {
			try {
				cognito.adminCreateUser((request) -> request.userPoolId(userPoolId).username(LocalApplication.USERNAME)
						.messageAction(MessageActionType.SUPPRESS));
			} catch (UsernameExistsException ex) {
				// Kept from an earlier run, given a new password
			}
			cognito.adminSetUserPassword((request) -> request.userPoolId(userPoolId).username(LocalApplication.USERNAME)
					.password(password).permanent(true));
		}

		// CloudFront takes some minutes to serve a new distribution
		awaitReady(address);

		// The same Playwright tests as locally
		ProcessBuilder playwright = new ProcessBuilder("pnpm", "test").directory(root.resolve("e2e").toFile())
				.inheritIO();
		playwright.environment().putAll(Map.of("CHECK_BASE_URL", address, "CHECK_LOCAL", "false", "CHECK_USERNAME",
				LocalApplication.USERNAME, "CHECK_PASSWORD", password, "CHECK_EMAIL_TO", email));
		int exit = playwright.start().waitFor();
		if (exit != 0) {
			System.out.println("Checks failed. If only sending email failed, SES may be waiting for " + email
					+ " to be verified: follow the link SES emailed it, then run the check again.");
		} else {
			System.out.println("All checks passed in AWS. An email was sent to " + email + ".");
		}
		System.exit(exit);
	}

	/**
	 * Waits until CloudFront serves the page and the function answers.
	 */
	private static void awaitReady(String address) throws Exception {
		HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
		long end = System.currentTimeMillis() + READY_TIMEOUT.toMillis();
		String waiting = null;
		while (System.currentTimeMillis() < end) {
			try {
				int page = client.send(HttpRequest.newBuilder(URI.create(address + "/")).GET().build(),
						HttpResponse.BodyHandlers.discarding()).statusCode();
				int api = client.send(HttpRequest.newBuilder(URI.create(address + "/auth/me")).GET()
						.timeout(Duration.ofSeconds(30)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
				if ((page == 200) && (api < 500)) {
					System.out.println("Application is answering");
					return;
				}
				waiting = "page " + page + ", function " + api;
			} catch (java.io.IOException ex) {
				waiting = ex.getClass().getSimpleName();
			}
			System.out.println("Waiting for CloudFront and the function (" + waiting + ")");
			Thread.sleep(15_000);
		}
		throw new IllegalStateException("Application not answering within " + READY_TIMEOUT + " (" + waiting + ")");
	}

	private static String required(String name) {
		String value = System.getenv(name);
		if ((value == null) || value.isBlank()) {
			throw new IllegalStateException("Set " + name);
		}
		return value;
	}

	/**
	 * Generates a password for this run only. It is never shown or logged.
	 */
	private static String generatePassword() {
		byte[] random = new byte[18];
		new SecureRandom().nextBytes(random);
		return "Ck1-" + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
	}

}
