# Apollo for Android

An unofficial Android app for Apollo Social, in Material 3 Expressive. Not affiliated with Apollo Social.

![Home, events, a story with a poll, and sending several photos and videos](docs/screens.webp)

## Install

Get the APK from the [latest release](https://github.com/blahajcoding/apollo-android/releases/latest). It needs Android 12 or newer. Android asks you to allow installs from wherever you open it, and Play Protect may warn you because it isn't from the Play Store. The app tells you about new versions and installs them from here; Settings, About, Updates checks right away.

**Try the demo** shows the app with made-up people, without an account.

If you already use Apollo with Apple on iPhone, signing in with Google makes a separate account. Use a session token to sign in to the one you have. A token gives full access to your account, so never put it in an issue or a screenshot.

## What it does

- Chats and groups, with photos, videos, voice messages, replies, reactions and editing
- Stories with text, polls, music, video, collaborators and audiences
- Events, notes, friends, profiles and privacy settings

There are no push notifications: Apollo sends those through Apple only.

## Build

You need JDK 21 and the Android SDK.

```sh
./gradlew :app:assembleDebug
./gradlew :apollo-client:test :app:testDebugUnitTest :app:lintDebug
```

`apollo-client` is a Kotlin port of the unofficial [apollo-sdk](https://github.com/blahajcoding/apollo-sdk). `app` is the app itself.

## Releases

GitHub Actions tests every push. On `main` it also builds a signed APK, kept with the run. To publish a new version, add a section to [`CHANGELOG.md`](CHANGELOG.md), raise `appVersion` in [`app/build.gradle.kts`](app/build.gradle.kts) and push. Installed copies find it within a few hours of being opened.

Bug reports are welcome. Please include your phone model and Android version.
