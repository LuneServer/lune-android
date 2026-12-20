# Releasing

Releases are built and published by the **Release** workflow (`.github/workflows/release.yml`). It is started by hand.

## Cut a release

1. Make sure `main` is green in CI.
2. In GitHub, open Actions, then Release, then Run workflow.
3. Enter a SemVer tag such as `v0.2.0`, or `v1.0.0-beta.1` for a pre-release. Tags with a suffix are marked as pre-releases automatically; you can also tick the pre-release box.
4. The workflow checks the tag, runs unit tests and lint, builds the release APK, and creates a GitHub Release with the APK and `SHA256SUMS.txt`.

The version name is the tag without `v`. The version code is `major * 10000 + minor * 100 + patch`.

## Signing

The APK is signed when the repo secrets `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD` are set. Without them the build is not signed with the release key.

## Release notes

Notes are generated from merged pull requests. Edit them after publishing so each release states which Lune server versions it supports.

## Later: beta channel

Plan to publish pre-releases to the Google Play internal or beta track, so testers get updates without sideloading. Not set up yet.
