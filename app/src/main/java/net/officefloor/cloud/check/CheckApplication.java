package net.officefloor.cloud.check;

import net.officefloor.cloud.authentication.CognitoHttpSecurity;
import net.officefloor.cloud.authentication.CognitoLoginManagedObjectSource;
import net.officefloor.cloud.cloudformation.AwsDeployment;
import net.officefloor.cloud.database.DatabaseDataSourceManagedObjectSource;
import net.officefloor.cloud.s3.FileStoreManagedObjectSource;
import net.officefloor.cloud.secrets.SecretsManagedObjectSource;
import net.officefloor.cloud.ses.EmailSenderManagedObjectSource;
import net.officefloor.compile.spi.office.OfficeArchitect;
import net.officefloor.compile.spi.office.OfficeManagedObjectSource;
import net.officefloor.compile.spi.office.OfficeSection;
import net.officefloor.frame.api.source.ServiceContext;
import net.officefloor.frame.internal.structure.ManagedObjectScope;
import net.officefloor.jpa.JpaManagedObjectSource;
import net.officefloor.jpa.JpaManagedObjectSource.DependencyType;
import net.officefloor.jpa.hibernate.HibernateJpaManagedObjectSource;
import net.officefloor.plugin.section.clazz.ClassSectionSource;
import net.officefloor.web.build.WebArchitect;
import net.officefloor.woof.WoofContext;
import net.officefloor.woof.WoofExtensionService;
import net.officefloor.woof.WoofExtensionServiceFactory;

/**
 * <p>
 * The check application: sign in with Cognito, by password or through Google,
 * Facebook, Apple and Amazon, notes kept in the database through JPA, images
 * kept in S3, and email sent through SES.
 * <p>
 * Every part comes from OfficeCloud, and describes its own infrastructure while
 * OfficeFloor compiles, so the same application runs locally against AWS
 * Emulator and for real in AWS.
 *
 * @author Daniel Sagenschneider
 */
public class CheckApplication implements WoofExtensionServiceFactory, WoofExtensionService {

	/**
	 * Setting of the application's origins, such as
	 * <code>https://localhost:8443</code>, checked against each request's
	 * <code>Origin</code>. Only needed locally: behind CloudFront, the address
	 * the deployer gives is used.
	 */
	public static final String ORIGINS = "officecloud.check.origins";

	/**
	 * Setting of the third party providers users may sign in with, separated by
	 * commas, such as <code>google,facebook,apple,amazon</code>. Each needs its
	 * app id and secret from the provider. None when not set.
	 */
	public static final String PROVIDERS = "officecloud.check.providers";

	/**
	 * Setting of the domain of the user pool's hosted sign in, needed with
	 * providers.
	 */
	public static final String COGNITO_DOMAIN = "officecloud.check.cognito.domain";

	/**
	 * Setting of the address email is sent from.
	 */
	public static final String EMAIL_FROM = "officecloud.check.email.from";

	/**
	 * Setting of whether the sending domain is in Route 53, so SES is verified
	 * through it.
	 */
	public static final String EMAIL_ROUTE53 = "officecloud.check.email.route53";

	/**
	 * Setting of what SES verifies: <code>address</code>, only the address email
	 * is sent from, as in AWS where it is a person's own; or <code>domain</code>,
	 * as locally. Defaults to <code>domain</code> when in Route 53, otherwise
	 * <code>address</code>.
	 */
	public static final String EMAIL_VERIFY = "officecloud.check.email.verify";

	/**
	 * Address email is sent from when not set.
	 */
	public static final String DEFAULT_EMAIL_FROM = "check@example.com";

	/**
	 * Name of the JPA persistence unit.
	 */
	public static final String PERSISTENCE_UNIT = "check";

	/**
	 * Obtains a setting, from a system property or, as on Lambda, its environment
	 * variable.
	 *
	 * @param name         Name of the setting.
	 * @param defaultValue Value when not set.
	 * @return Value.
	 */
	static String setting(String name, String defaultValue) {
		String value = System.getProperty(name);
		if ((value == null) || value.isBlank()) {
			value = System.getenv(AwsDeployment.environmentVariable(name));
		}
		return ((value == null) || value.isBlank()) ? defaultValue : value;
	}

	/*
	 * ================= WoofExtensionService ===================
	 */

	@Override
	public WoofExtensionService createService(ServiceContext context) throws Throwable {
		return this;
	}

	@Override
	public void extend(WoofContext context) throws Exception {
		OfficeArchitect office = context.getOfficeArchitect();
		WebArchitect web = context.getWebArchitect();

		// Settings given when built also reach the function on Lambda
		AwsDeployment.getCurrent().ifPresent((deployment) -> {
			for (String name : new String[] { EMAIL_FROM, EMAIL_VERIFY, PROVIDERS, COGNITO_DOMAIN }) {
				String value = setting(name, null);
				if (value != null) {
					deployment.getTemplate().setting(name, value);
				}
			}
		});

		// Secrets, kept in Parameter Store
		office.addOfficeManagedObjectSource("SECRETS", SecretsManagedObjectSource.class.getName())
				.addOfficeManagedObject("SECRETS", ManagedObjectScope.THREAD);

		// Sign in with Cognito, with the standard endpoints under /auth
		String origins = setting(ORIGINS, null);
		String providers = setting(PROVIDERS, null);
		CognitoHttpSecurity.addCognitoSecurity("COGNITO", CognitoHttpSecurity.DEFAULT_SESSIONS_TABLE, origins,
				context.getHttpSecurityArchitect(), office, (login) -> {
					// The application's own user pool, described for the deployment
					if (providers != null) {
						// Behind CloudFront, on the address the deployer gives
						login.addProperty(CognitoLoginManagedObjectSource.PROPERTY_PROVIDERS, providers);
						login.addProperty(CognitoLoginManagedObjectSource.PROPERTY_CALLBACK_URL,
								((origins == null) ? "" : origins.split(",")[0].trim()) + "/auth/callback");
						String domain = setting(COGNITO_DOMAIN, null);
						if (domain != null) {
							login.addProperty(CognitoLoginManagedObjectSource.PROPERTY_DOMAIN, domain);
						}
					}
				});
		CognitoHttpSecurity.addLoginEndpoints("/auth", web, office);

		// Database: DSQL in AWS, PostgreSQL locally, through JPA
		office.addOfficeManagedObjectSource("DATA_SOURCE", DatabaseDataSourceManagedObjectSource.class.getName())
				.addOfficeManagedObject("DATA_SOURCE", ManagedObjectScope.THREAD);
		OfficeManagedObjectSource jpa = office.addOfficeManagedObjectSource("JPA",
				HibernateJpaManagedObjectSource.class.getName());
		jpa.addProperty(JpaManagedObjectSource.PROPERTY_PERSISTENCE_UNIT, PERSISTENCE_UNIT);
		jpa.addProperty(JpaManagedObjectSource.PROPERTY_DEPENDENCY_TYPE, DependencyType.datasource.name());
		jpa.addOfficeManagedObject("JPA", ManagedObjectScope.THREAD);

		// Email through SES
		OfficeManagedObjectSource email = office.addOfficeManagedObjectSource("EMAIL",
				EmailSenderManagedObjectSource.class.getName());
		email.addProperty(EmailSenderManagedObjectSource.PROPERTY_FROM, setting(EMAIL_FROM, DEFAULT_EMAIL_FROM));
		boolean isRoute53 = Boolean.parseBoolean(setting(EMAIL_ROUTE53, "false"));
		if (isRoute53) {
			email.addProperty(EmailSenderManagedObjectSource.PROPERTY_ROUTE53, "true");
		}
		email.addProperty(EmailSenderManagedObjectSource.PROPERTY_VERIFY,
				setting(EMAIL_VERIFY, isRoute53 ? "domain" : "address"));
		email.addOfficeManagedObject("EMAIL", ManagedObjectScope.THREAD);

		// Files in S3, uploaded and downloaded directly by the browser
		OfficeManagedObjectSource files = office.addOfficeManagedObjectSource("FILES",
				FileStoreManagedObjectSource.class.getName());
		if (origins != null) {
			files.addProperty(FileStoreManagedObjectSource.PROPERTY_ORIGINS, origins);
		}
		files.addOfficeManagedObject("FILES", ManagedObjectScope.THREAD);

		// The application's API
		OfficeSection api = office.addOfficeSection("API", ClassSectionSource.class.getName(),
				CheckApi.class.getName());
		office.link(web.getHttpInput(false, "GET", "/api/notes").getInput(), api.getOfficeSectionInput("listNotes"));
		office.link(web.getHttpInput(false, "POST", "/api/notes").getInput(), api.getOfficeSectionInput("addNote"));
		office.link(web.getHttpInput(false, "POST", "/api/email").getInput(), api.getOfficeSectionInput("sendEmail"));
		office.link(web.getHttpInput(false, "GET", "/api/images").getInput(), api.getOfficeSectionInput("listImages"));
		office.link(web.getHttpInput(false, "POST", "/api/images").getInput(), api.getOfficeSectionInput("addImage"));
		office.link(web.getHttpInput(false, "GET", "/api/providers").getInput(),
				api.getOfficeSectionInput("listProviders"));
	}

}
