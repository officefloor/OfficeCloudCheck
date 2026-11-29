# OfficeCloud Check

An application that checks OfficeCloud and OfficeFloor working together.
It runs locally against AWS Emulator, and will be deployed for real into AWS, checked with the same Playwright tests, then removed.

As new versions of OfficeCloud and OfficeFloor are built, this application shows they still work for real.
Later it can grow, or be joined by other applications, to check OfficePayment and the rest.

Licence: Apache 2.0.

## What it checks

| Part | Locally | In AWS |
| --- | --- | --- |
| Front end | Built by Vite with the OfficeCloud plugin, served on the same origin as the API | S3 behind CloudFront, with its security headers |
| Sign in | Cognito in AWS Emulator | Cognito |
| Notes kept in the database | PostgreSQL 16 in Docker, as the emulator's DSQL cannot yet run JPA | Aurora DSQL |
| Email | SES in AWS Emulator, and the test reads the email received | SES, sent to your own address |
| API | The Lambda handler, in this JVM | Lambda behind a function URL, behind CloudFront and WAF |

## Layout

| Folder | What it holds |
| --- | --- |
| `app` | The back end: an OfficeFloor application using OfficeCloud's sign in, database, email and Lambda hosting. `LocalCheckTest` runs the whole check locally |
| `web` | The front end: plain browser code built with Vite and `officecloud-vite-plugin` |
| `e2e` | The Playwright tests. They are given the application's address, so they run the same locally and in AWS |

## Running locally

Needs Java 17 or later, Maven 3.9, Node 20 or later and Docker.
Build OfficeCloud first, with `mvn -f bom/pom.xml install` in `~/OfficeCloud`, as this uses its snapshot.
The front end takes the Vite plugin from `../OfficeCloud/frontend/vite-plugin` until it is published.

```
mvn verify
```

This starts AWS Emulator and PostgreSQL in Docker, builds the front end, opens the application, which deploys what it describes to the emulator, makes a user with a password for that run only, and runs the Playwright tests.

The first run downloads Playwright's Chromium: `npx playwright install chromium` in `e2e`.

## Using it in your browser

```
./run-local
```

This starts the application locally, as the check does, at `https://localhost:8443`, and opens it in your default browser.
It asks for a password to sign in with, at least 12 characters, unless `CHECK_PASSWORD` is set. Sign in as `check-user`.
The password is never shown or logged.
Email sent to any address at `example.com` is kept in AWS Emulator.
The certificate is made for each run, so the browser asks you to trust it.
Press Enter or Ctrl+C to stop.

Options go before anything else: `./run-local -Dcheck.port=9443 -Dcheck.open=false`.

## Running the Playwright tests on their own

Against any running copy of the application:

| Variable | Meaning |
| --- | --- |
| `CHECK_BASE_URL` | Address of the application |
| `CHECK_LOCAL` | `true` when local, to trust its self signed certificate |
| `CHECK_USERNAME` | User to sign in as |
| `CHECK_PASSWORD` | Password of that user. Never logged or stored |
| `CHECK_EMAIL_TO` | Address to send the email to |

```
cd e2e && npm test
```

## Next

Deploying for real into AWS, then removing everything afterwards. This needs OfficeCloud's deployer, an AWS account to check in, and a region.
