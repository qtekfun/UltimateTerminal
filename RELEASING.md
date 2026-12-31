<!--
SPDX-FileCopyrightText: 2026 UltimateTerminal contributors
SPDX-License-Identifier: GPL-3.0-or-later
-->

# Releasing

## Versions

- The version lives in one place: `appVersion` in `gradle.properties`, as plain SemVer: `1.2.3`. There are no release candidates.
- The Android version code is derived from it, never set by hand: `(MAJOR*10000 + MINOR*100 + PATCH) * 100 + 99`. So `0.1.12` is `11299`. The 99 keeps every version above the release candidates there were until December 2026.
- Before 1.0.0 the app is `0.x`.

## Signing (one time)

Releases are signed with the project's own key, and the builds are reproducible: F-Droid builds the same source, checks that its APK matches the one published here and then ships ours. That way the app can be updated from F-Droid or from here interchangeably.

1. Create the key, and keep the file and passwords somewhere safe and **backed up**: if the key is lost, users would have to uninstall to update.
   ```sh
   keytool -genkeypair -v -keystore ultimateterminal-release.jks -alias ultimateterminal \
     -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Add these secrets to the repository (Settings → Actions → Secrets). Only the job that signs sees them, and nothing of the project runs there:
   - `UT_KEYSTORE_BASE64`: `base64 -w0 ultimateterminal-release.jks`
   - `UT_KEYSTORE_PASSWORD`, `UT_KEY_ALIAS` (`ultimateterminal`), `UT_KEY_PASSWORD`
3. For F-Droid, give them the certificate fingerprint (`AllowedAPKSigningKeys` in its metadata):
   ```sh
   keytool -list -v -keystore ultimateterminal-release.jks -alias ultimateterminal | grep SHA256
   ```

`./gradlew assembleRelease` always builds an unsigned APK, which is what F-Droid does before comparing.

## Making a release

1. Move the `[Unreleased]` notes in `CHANGELOG.md` under `## [X.Y.Z] - YYYY-MM-DD`.
2. Write a short summary for the stores in `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` and `es-ES/changelogs/<versionCode>.txt` (at most 500 characters).
3. Set `appVersion=X.Y.Z` in `gradle.properties`.
4. Commit (`chore: release X.Y.Z`), merge to `master`, then tag and push the tag:
   ```sh
   git tag vX.Y.Z && git push origin vX.Y.Z
   ```
5. The **Release** workflow checks that the tag matches `appVersion`, runs `./gradlew check`, builds, signs and publishes a release with the APK, its SHA-256 and the notes of that version. Run by hand, it is a dry run that publishes nothing.
6. F-Droid picks the new tag up by itself (`UpdateCheckMode: Tags`).

## Reproducible builds

What makes the APK reproducible, and what to keep that way:

- **Version:** derived from `appVersion` only (see above); no dates, no git hash (`vcsInfo.include = false`, no `git describe`).
- **Toolchain pinned:** JDK 21, Gradle 9.8 (wrapper with checksum), AGP and Kotlin in `libs.versions.toml`, NDK `28.2.13676358` and CMake `3.31.6` in `app/build.gradle.kts`, all dependencies verified by `gradle/verification-metadata.xml`.
- **Sources pinned:** proot is a git submodule at a fixed tag (`third_party/proot`), talloc is vendored with the SHA-256 of its tarball; nothing is downloaded during the build.
- **Native code:** compiled with `-ffile-prefix-map=<checkout>=.`, so the checkout path does not end up in the binaries; `PROOT_VERSION` is a constant, not `git describe`.
- **No Google blob:** `dependenciesInfo` is off.

Check it before the first release (and after touching the native build): build `assembleRelease` unsigned from two different checkout paths and compare the APK contents (`diffoscope`, or at least the `lib/*/*.so` hashes). Differences in the native libraries almost always come from an absolute path or a timestamp.

## F-Droid

`fdroid/com.alforjadigital.ultimateterminal.yml` is the app's metadata as submitted to [fdroiddata](https://gitlab.com/fdroid/fdroiddata) (`metadata/com.alforjadigital.ultimateterminal.yml`). It has no comments because fdroiddata's tools remove them. F-Droid builds each tagged version with JDK 21 like CI, **with `submodules: true`** (proot is built from the submodule) and the pinned NDK, checks that its APK matches ours (`Binaries`, `AllowedAPKSigningKeys`) and then publishes ours.

Before the first submission:

- Replace `AllowedAPKSigningKeys` with the certificate fingerprint (see Signing).
- Update `versionName`, `versionCode`, `commit` and `CurrentVersion*` to the first final release tag.
- Declare any anti-feature that applies and check F-Droid's inclusion policy. The app downloads Linux root filesystems chosen and started by the user and runs them; review whether that needs a note.
- Metadata and screenshots (`fastlane/`) belong to T20; third-party licenses are in `THIRD_PARTY_NOTICES.md`.
