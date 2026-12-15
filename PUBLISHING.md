# Publish to GitLab Maven Package Registry

The Maven group is `io.github.ahmadrahahleh91`. Each library module has its own artifact ID. The release version comes from `VERSION_NAME` in [gradle.properties](gradle.properties).

## Verify the publications

Use macOS with Xcode, JDK 21, and the Android SDK listed in the README. One build produces Android and Apple artifacts, along with JVM artifacts for modules that configure a JVM target.

```bash
verification_repo=$(mktemp -d)
./gradlew --no-configuration-cache -PsignAllPublications=false \
  -Dmaven.repo.local="$verification_repo" publishToMavenLocal
```

## Configure the publishing target

In the GitLab distribution project, enable the Package Registry and public downloads. Create a project deploy token with `read_package_registry` and `write_package_registry` scopes. See the [GitLab Maven documentation](https://docs.gitlab.com/user/packages/maven_repository/).

The shared GitLab distribution project uses ID `89599810`. In GitHub Actions, set the repository variable `GITLAB_MAVEN_PROJECT_ID` to this ID. Set the secrets `GITLAB_MAVEN_TOKEN`, `SIGNING_KEY` and `SIGNING_PASSWORD`. Use an ASCII-armored private signing key and the corresponding passphrase.

Run **Actions → Release → Run workflow**. Choose `verify` to exercise the publication build or `release` to publish the signed artifacts to GitLab.

For a signed local release, inject the Gradle properties `gitLabMavenProjectId`, `gitLabMavenToken`, `signingInMemoryKey` and `signingInMemoryKeyPassword` using Gradle project environment variables. Run `./gradlew --no-configuration-cache publishAllPublicationsToGitLabRepository`.

Verify the POM and Gradle module metadata via the public GitLab Maven endpoint after publishing. The release includes source JARs.


## Publish to Maven Central

Set `CENTRAL_USERNAME` and `CENTRAL_PASSWORD` to a Central Portal user token in GitHub Actions secrets. The existing `SIGNING_KEY` and `SIGNING_PASSWORD` are used for both registries.

Run the Release workflow with `central-stage` to upload a signed deployment for review, or `central-release` for automatic publication. The `release` mode continues to publish to GitLab. Each published Central version is immutable.

After publishing, check that the same version is available on Google's Maven Central mirror. Klibs.io discovers multiplatform artifacts from that mirror and the public GitHub repository.
