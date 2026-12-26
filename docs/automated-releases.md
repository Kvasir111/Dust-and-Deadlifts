# Automated GitHub releases

[Back to the release guide](releasing.md)

The [release workflow](../.github/workflows/release.yml) builds, tests, lints and signs the app on GitHub, then publishes the APK and checksum. Pushing a stable version tag is the release trigger. A manual **Run workflow** checks the setup without publishing.

## One-time setup

1. Keep your existing `keystore.properties` and permanent signing key configured locally. The key must be the same one used for previous releases.
2. From the project root, run:

   ```sh
   ./scripts/export-github-signing.sh
   ```

   This verifies the key, alias, passwords and public certificate against the existing release certificate. It creates four owner-only files under `.local-tools/github-signing-secrets/`, which is ignored by Git. It prints paths only. The values are raw GitHub secret values, with Java-properties escapes already handled.

3. Open the repository's [Actions secrets settings](https://github.com/Kvasir111/Dust-and-Deadlifts/settings/secrets/actions). Choose **New repository secret** once for each row. Paste the contents of the corresponding local file into the Secret field:

   | Secret name | Local file |
   | --- | --- |
   | `ANDROID_KEYSTORE_BASE64` | `ANDROID_KEYSTORE_BASE64.txt` |
   | `ANDROID_STORE_PASSWORD` | `ANDROID_STORE_PASSWORD.txt` |
   | `ANDROID_KEY_ALIAS` | `ANDROID_KEY_ALIAS.txt` |
   | `ANDROID_KEY_PASSWORD` | `ANDROID_KEY_PASSWORD.txt` |

   These values belong only in GitHub's encrypted secrets, not source files, issues or chat. No personal access token is needed: the workflow uses GitHub's temporary `GITHUB_TOKEN` to publish releases.

4. Delete only the private export folder after adding the secrets. Keep the original keystore, its secure backup and local signing configuration. To regenerate export files later, remove the previous export folder before running the helper again.
5. Commit and push the automation source files to `main`. Neither the keystore, `keystore.properties` nor the private exports should appear in Git changes.
6. On GitHub, open **Actions → Publish signed Android release → Run workflow**, select `main` and run it. This uses the source version currently on `main`, checks/signs/packages it and removes the temporary signing files. **It does not publish or change an existing release.** A green run verifies the hosted SDK and signing setup. Manual runs do not upload downloadable artifacts.

The helper requires a local JDK 17+ and a Linux/macOS shell. GitHub uses Temurin 21, matching the vendor-neutral Gradle daemon criteria, the checked-in Gradle wrapper and explicit Android SDK packages matching the project. Action versions are pinned by commit. If repository policy blocks Actions from writing releases, allow the workflow's requested `contents: write` permission.

GitHub's [secrets documentation](https://docs.github.com/en/actions/how-tos/write-workflows/choose-what-workflows-do/use-secrets) describes the settings and encrypted storage.

## Each future release

For example, to publish **0.7.1** after 0.7.0:

1. Set `versionName = "0.7.1"` and increase `versionCode` to `9` in `app/build.gradle.kts`.
2. Write `docs/releases/0.7.1.md`. These notes become the GitHub release description.
3. Commit and push the release-ready source to `main`.
4. From the VS Code terminal, tag that commit and push the tag:

   ```sh
   git tag v0.7.1
   git push origin v0.7.1
   ```

The workflow then:

- Confirms the tagged commit is in `main`, the tag matches `versionName`, `versionCode` increases and release notes exist.
- Rejects an existing release/draft for the same tag or a version older than the published stable version.
- Runs the host safety tests, release JVM tests and lint, and builds a signed production APK.
- Confirms the certificate matches the public fingerprint pinned in `.github/release-signing.sha256`.
- Creates `Dust-and-Deadlifts-0.7.1.apk` and its `.sha256`, uploads both to a draft and publishes it as the latest stable release.
- Removes temporary signing files. Signing material is never uploaded as an artifact or included in a dependency cache.

Use a **new** version/tag for each release. Do not push a replacement `v0.6.0` tag to test automation; that release already exists. Ordinary commits, pull requests and manual workflow runs do not publish. Pull requests and pushes to `main` run the separate [checks workflow](../.github/workflows/checks.yml), which builds the preview, tests and lints without signing secrets. In-app update checks continue to use the latest stable release with the expected APK name; existing polling and notification preferences still apply.

## Failed runs

Open the failed step in Actions. Missing secrets, a mismatched version, an unchanged version code or an incorrect signing key stop publication. Fix source issues in a new commit/version; fix secret/configuration issues and use **Re-run jobs** on the intended tag when its source remains correct.

If uploading failed after a draft was created, inspect the release first. Remove only the failed, unpublished draft before retrying. An already published release is never overwritten by the workflow. If the final publish request lost its response, the release may already be public; check before retrying.

The current change was validated locally with actionlint, host tests and production release checks. Use a checks-only GitHub **Run workflow** to verify the hosted environment and configured secrets before pushing a publication tag. Local builds still work with `./scripts/prepare-release.sh` as described in the [manual release guide](releasing.md).

## CLI publication from this workstation

GitHub CLI is installed in the user bin directory. Authenticate with `gh auth login --hostname github.com --git-protocol https --web`, then run `gh auth setup-git --hostname github.com`. Approve the one-time code in your browser; never paste passwords or tokens into chat. After source checks pass, commit and push the release-ready source, run the checks-only workflow, then push the matching `v*` tag. The four Actions signing secrets were configured on December 11, 2026; the temporary local export folder was removed after verifying their names. Keep the original signing key and private local configuration.
