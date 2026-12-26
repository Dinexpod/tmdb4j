# Release checklist

1. Use JDK 25 for Gradle and install JDKs 17 and 21 for compatibility tests.
2. Set the release version in `build.gradle.kts` and document API changes in `NEWS.md`.
3. Run `./gradlew clean build testJava17 testJava21 --continue`. Confirm the Java 17 target in the JAR and the generated Gradle module metadata.
4. Review the diff, confirm the remote branch and wait for CI on the release commit.
5. Use a clean checkout of that commit. Configure the existing GnuPG signing key and Central Portal user token outside the repository. The build reads `SONATYPE_USERNAME` and `SONATYPE_PASSWORD` from the environment or user Gradle properties.
6. Run `./gradlew nmcpZipAllPublications`. Check the coordinates, binary, sources, Javadoc, POM, Gradle module metadata, checksums and signatures. Keep signing material out of the bundle.
7. Run `./gradlew publishAllPublicationsToCentralPortal` once. This project uses `USER_MANAGED` publishing. Inspect the pending deployment in [Central Portal](https://central.sonatype.com/publishing/deployments). Publish the validated deployment for the exact version. Check its status before retrying any interrupted upload.
8. Verify the published artifacts against the signed bundle, test resolution from Maven Central and publish the GitHub release for the same commit and version tag.
