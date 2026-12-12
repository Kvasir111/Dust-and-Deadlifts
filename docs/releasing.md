# Publishing releases

[Back to the README](../README.md)

For automatic signed builds and uploads, use the [GitHub Actions release setup](automated-releases.md). After its one-time secret setup, pushing a version tag tests, signs and publishes the release. A manual Actions run checks the setup without publishing. The steps below remain available for local/manual releases.

For an existing signing setup, start by increasing `versionCode` and `versionName` in [`app/build.gradle.kts`](../app/build.gradle.kts), then follow steps 3–5 using the new version. **Reuse the original signing key.** The `0.4.0` filenames and tag below are examples; every tag, asset filename and APK version must match the version you are publishing.


A GitHub **Release** is a versioned download page. Its **Assets** list can contain an APK that users install directly. GitHub's automatically generated Source code ZIP/tar.gz files are for developers; class members should download the APK. Your repository is `Kvasir111/Dust-and-Deadlifts` and must remain public for unauthenticated in-app checks.

### 1. Create your permanent signing key once

In Android Studio, open **Build → Generate Signed App Bundle / APK → APK → Next → Create new…**. Save the keystore outside this Git repository, for example in a private `android-keys` directory. Choose an alias such as `dust-and-deadlifts` (`key0` is also fine), strong passwords stored in your password manager, and a long validity period (at least 25 years). Save the key; you can cancel the build wizard after creating it because the script below builds the APK.

Keep a secure backup of the keystore, alias and passwords. Future APKs must use this same key so Android can update the installed app while retaining its records. Losing this key can mean users must reinstall and restore backups. Never attach the key or passwords to a release, commit them, or paste them into chat. The first public release should use this key rather than the emulator's debug key.

### 2. Configure signing locally

Copy [`keystore.properties.example`](../keystore.properties.example) to **`keystore.properties`** in the repository root and replace all four placeholder values with your keystore's absolute path, passwords and alias. This private file and common key-file extensions are ignored by Git. Protect the properties file locally (`chmod 600 keystore.properties` on Linux). Java properties treat backslashes as escapes, so escape backslashes if they occur in a password or path.

### 3. Build the downloadable files

Use a terminal in the project root, with `JAVA_HOME` pointing at JDK 21 or Android Studio’s bundled JDK 25 and `ANDROID_HOME` pointing at your Android SDK. Then run:

```sh
./scripts/prepare-release.sh
```

This builds the production release variant, runs release unit tests and lint, verifies the APK signature, rejects unsigned/debug/preview packages, and creates:

```text
app/build/outputs/github/Dust-and-Deadlifts-0.4.0.apk
app/build/outputs/github/Dust-and-Deadlifts-0.4.0.apk.sha256
```

If you already clicked Finish in Android Studio's signing wizard, you can package that signed APK without creating `keystore.properties` or entering passwords again:

```sh
python3 scripts/package_release.py --metadata app/release/output-metadata.json
```

Use the actual alias saved in the keystore if you later configure `keystore.properties`; do not change aliases just to match an example.

It also prints the public signing-certificate fingerprint. Keep a copy of that fingerprint for comparison on future builds. The `.sha256` file is an optional download-integrity checksum. Only distribute an APK produced using your permanent key. Do not upload `app-debug.apk` or `app-release-unsigned.apk`.

Install the signed APK on your own phone first and try logging/exporting/restoring a record. Android may ask you to allow installs from the browser or file app you use to open it. Keep that permission limited to the source you use. Downloading an APK does not install it automatically.

### 4. Commit and push the release-ready source

Review the changes in Android Studio's Git window, **Commit**, then **Push** to `main`. Check that no signing files or passwords appear in the changes. The release tag should point to the source used to build the APK.

### 5. Create the release on GitHub

1. Open [the new-release form](https://github.com/Kvasir111/Dust-and-Deadlifts/releases/new).
2. Under **Choose a tag**, enter **`v0.4.0`**, choose to create the new tag, and select `main` as the target.
3. Set the title to **Dust & Deadlifts v0.4.0**.
4. Add release notes, for example:

   ```text
   First public release of Dust & Deadlifts.
   - AFT scores, body composition, GPS/manual rucks and four-mile runs.
   - Progress charts, achievements, and the Trail Veteran monke theme.
   - Optional GitHub update checks and background alerts.
   Requires Android 8.0 or newer.
   Download Dust-and-Deadlifts-0.4.0.apk under Assets to install.
   Fitness records stay on your device. Export a JSON backup before uninstalling.
   ```

5. Drag in **`Dust-and-Deadlifts-0.4.0.apk`** and its `.sha256` file. Wait for both uploads to finish.
6. Keep **pre-release** unchecked and select **Set as the latest release** if offered. Stable in-app checks intentionally ignore drafts and prereleases.
7. **Save draft** first if you want to review everything, then **Publish release**. Nothing is downloadable publicly until you publish.

Share this permanent link with the class:

**https://github.com/Kvasir111/Dust-and-Deadlifts/releases/latest**

Users expand **Assets**, download the APK, open it and approve Android's installation prompt. They do not need a GitHub account, Android Studio or the source-code archives. Future properly signed installs update the app in place; do not tell users to uninstall to update.

### 6. Publish subsequent versions

In [`app/build.gradle.kts`](../app/build.gradle.kts), increase **both** fields for every release. For example:

```kotlin
versionCode = 6
versionName = "0.4.1"
```

Build again with the same keystore, test, commit and push, then create tag **`v0.4.1`**, attach the newly produced **`Dust-and-Deadlifts-0.4.1.apk`**, and publish it as the latest stable release. Do not reuse an old APK under a new tag or edit a published version's contents. The tag, APK filename and APK's own version must agree. The helper packages the version currently built; no hardcoded renaming is needed.

When all phones are on the first signed release, a useful verification is installing your next signed version over it and confirming an existing test record remains. An app on the latest version reports that it is up to date; publish a higher stable version to exercise the update flow.

References: [GitHub release instructions](https://docs.github.com/en/repositories/releasing-projects-on-github/managing-releases-in-a-repository), [Android app signing](https://developer.android.com/studio/publish/app-signing).


## How the app discovers updates

The app checks the public latest-release endpoint for `Kvasir111/Dust-and-Deadlifts`. The source now accepts stable tags in the form `vMAJOR.MINOR.PATCH` or `MAJOR.MINOR.PATCH` with a nonempty uploaded asset named exactly `Dust-and-Deadlifts-MAJOR.MINOR.PATCH.apk` at the expected HTTPS GitHub download URL. Drafts, prereleases and releases without the expected APK do not qualify. The published 0.5.0 and 0.6.0 APKs require the `v` prefix, so continue publishing `v`-prefixed tags for compatibility with existing installations. The corrected parser must ship in a new version; it does not change already-installed APKs.

Automatic checks on app open are enabled by default and limited to once per 24 hours after a successful check. Failed checks use an increasing retry delay starting at 15 minutes; manual checks bypass that client delay but respect GitHub rate-limit deadlines. Optional background alerts are off by default and check approximately daily; Android scheduling, connectivity and GitHub rate limits can delay them. This is polling, so publishing does not immediately notify every device.

To verify an upgrade, install the previous signed version, save a record, publish the newer version, and use **Settings → App updates → Check for updates**. Follow the release link, install the new APK over the existing app, and confirm the record remains. Check optional background notification delivery separately on a physical device.
