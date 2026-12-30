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
| Sign in with a password | Cognito in AWS Emulator | Cognito |
| Sign in through Google, Facebook, Apple and Amazon | Cognito in AWS Emulator, with a local page standing in for Cognito's hosted sign in and the provider | Checked by hand, as Playwright cannot use real accounts. Each provider needs its app id and secret |
| Images uploaded and shown | S3 in AWS Emulator, served on the application's origin, as the emulator refuses browsers from another site | Straight between the browser and S3, through the bucket's CORS rules |
| Notes kept in the database | PostgreSQL 16 in Docker, as the emulator's DSQL cannot yet run JPA | Aurora DSQL |
| Email | SES in AWS Emulator, and the test reads the email received | SES, sent to your own address |
| API | The Lambda handler, in this JVM | Lambda behind a function URL, behind CloudFront and WAF |

## Layout

| Folder | What it holds |
| --- | --- |
| `app` | The back end: an OfficeFloor application using OfficeCloud's sign in, database, email and Lambda hosting. `LocalCheckTest` runs the whole check locally |
| `web` | The front end: plain browser code built with Vite and `@officefloor/officecloud-vite` |
| `e2e` | The Playwright tests. They are given the application's address, so they run the same locally and in AWS |

## Running locally

Needs Java 17 or later, Maven 3.9, Node 20 or later and Docker.
Build OfficeCloud first, with `mvn -f bom/pom.xml install` in `~/OfficeCloud`, then OfficeAuthentication, with `mvn install` in `~/OfficeAuthentication`, then OfficeBuild, with `mvn -f bom/pom.xml install` in `~/OfficeBuild`, as this uses their snapshots.
The front end takes the Vite plugin from `../OfficeCloud/frontend/vite-plugin`, not npm, so what is checked is what is built here.

```
mvn verify
```

This starts AWS Emulator and PostgreSQL in Docker, builds the front end, opens the application, which deploys what it describes to the emulator, makes the user, and runs the Playwright tests.

The first run downloads Playwright's Chromium: `pnpm exec playwright install chromium` in `e2e`.

## Using it in your browser

```
./run-local
```

This starts the application locally, as the check does, at `https://localhost:8443`, and opens it in your default browser.
Sign in as `check-user` with the password `Local-Check-Passw0rd`. It is only ever used locally.
Or sign in through Google, Facebook, Apple or Amazon. Locally, a page stands in for them and offers `check-user`.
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
| `CHECK_PASSWORD` | Password of that user |
| `CHECK_EMAIL_TO` | Address to send the email to |

```
cd e2e && pnpm test
```

## Checking in AWS

```
CHECK_AWS_PROFILE=<profile> CHECK_EMAIL=<your address> ./aws-check
```

This builds the front end and the application, deploys them into AWS with `officebuild:deploy`, from OfficeBuild, makes the user with a password for that run only, waits for CloudFront, runs the same Playwright tests against the address, then removes everything with `officebuild:destroy`.

* `CHECK_AWS_PROFILE` is the AWS profile to sign in with, such as one set up with `aws login` for the check account. The AWS command line is only used by you, to sign in. The deployer uses the Java SDK.
* `CHECK_EMAIL` is your own address. Email is sent from it and to it. The first time, SES emails it a link to follow, so the email check fails until it is followed. The verification is kept when the application is removed, so it is followed only once.
* `./aws-check --keep` leaves the application deployed, to look at it in a browser. `./aws-check --destroy` removes it afterwards.
* The first deployment asks for the user name and password of the application's first administrator, so you can sign in yourself. Press Enter at the password to skip it. It is created with no email, and never asked again while there is an administrator. Or give them as `OFFICECLOUD_ADMINISTRATOR_USERNAME` and `OFFICECLOUD_ADMINISTRATOR_PASSWORD`.
* To add another user, or set a new password, run in this folder: `mvn -pl app net.officefloor.build:officebuild-maven-plugin:user -Dofficebuild.profile=$CHECK_AWS_PROFILE`.

It runs in Sydney, `ap-southeast-2`, with only its WAF and its alarm in `us-east-1`, where CloudFront needs them. A first deployment takes some minutes, mostly CloudFront, and removing it takes 10 to 20 minutes while CloudFront removes the distribution from every edge. Signing in through the providers is checked by hand in AWS: each provider needs an app registered with it, its plug in deployed, by taking away its `test` scope in `app/pom.xml`, its app id and secret given through `OFFICECLOUD_SECRET_<NAME>` environment variables, and a Cognito domain.
