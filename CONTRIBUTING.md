# Contributing

Thanks for helping with Lune Android.

## Licence

Lune Android is licensed under the [AGPL-3.0](LICENSE). By contributing, you agree that your contribution is accepted under the same licence.

## Before you start

For anything bigger than a small fix, open an issue first so we can agree on the approach. Security problems go through [SECURITY.md](SECURITY.md), not public issues.

## Build and test

You need JDK 17 and the Android SDK.

```bash
./gradlew :core:network:testDebugUnitTest :app:tv:testDebugUnitTest
./gradlew :app:tv:lintDebug
./gradlew :app:tv:assembleDebug
```

Read [AGENTS.md](AGENTS.md) for architecture and design rules. Update it when you change architecture or behaviour.

## Pull requests

- Branch from `main` and keep the change focused.
- Use a [conventional commit](https://www.conventionalcommits.org/) title, such as `fix(player): keep subtitles after seek`.
- Add or update tests, and check the change on a real Android TV device or emulator.
- CI must be green before merge.
- Write copy in plain sentence case.
