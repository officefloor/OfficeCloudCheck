# OfficeCloud Check

Checks OfficeCloud and OfficeFloor working together: locally against AWS Emulator, and for real in AWS.
See [README.md](README.md) for what it checks and how to run it.

The rules of OfficeCloud apply here too: see `~/OfficeCloud/CLAUDE.md`. In particular:

* No Spring. AWS SDK for Java 2.x only. No SAM, CDK or AWS command line.
* Secrets never appear in logs, error messages, code, templates or repositories. Locally the test user has a known password, as it is only ever used against the emulator. In AWS, the password is made for each run and passed only through the environment.
* Everything costs nothing while small. Anything deployed to AWS for a check is removed afterwards.
* All dependencies must be Apache 2.0 compatible. No telemetry.
* Tabs in Java, Java 17, match the surrounding style.
* The same writing style for documents and replies: short sentences, no dashes in prose, plain words.

This repository depends on OfficeCloud, and later on OfficePayment and others. They never depend on it.

Build with `mvn verify`.

* `test-local.sh` runs this check, against every part as built locally. It has no `build-local.sh`, as it holds only tests. OfficeBootstrap's `build-all.sh` runs it after every repository is built, so how it is run is decided here. It needs Docker, Node 20 or later, and the snapshots of OfficeCloud, OfficeAuthentication and OfficeBuild installed, in that order. OfficeBuild holds the tools that deploy it.

Commit directly to `main`, only when asked.
