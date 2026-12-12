# Harness Pocket

<img src="docs/harness-pocket-icon.png" width="100" alt="Harness Pocket icon">

**DeepSeek Harness for Android: a native mobile client that returns finished files in chat.**

Harness Pocket is an independent Android fork of [DSH Mobile](https://github.com/sorsama/deepseek-harness-mobile). Connect to your own [DeepSeek Harness](https://github.com/deepseek-ai/deepseek-harness) host or run Harness on a supported phone without Termux. Pocket is a client and runtime wrapper, not a model or a model subscription.

[**Download the Android APK (v0.25.6)**](https://github.com/gennadyyvorobev-max/harness-pocket/releases/download/v0.25.6/Harness-Pocket-0.25.6.apk) · [Release notes](https://github.com/gennadyyvorobev-max/harness-pocket/releases/tag/v0.25.6)

## What you can do

- **Get files in chat.** Ask for a spreadsheet, report, or slide deck, then open or save the supported file from its card. The on-device runtime includes an offline renderer for XLSX, DOCX, PDF, and PPTX. Model responses may still require an internet connection and a provider key.
- **Keep chat readable.** The chat shows an activity indicator while the agent works. Open **Trajectory** for detailed execution events; questions and approval requests still appear where you can act on them.
- **Keep useful tools one tap away.** From **+ → Functions**, ask for a small calculator, form, or text tool. Try it on sample input before installing it. Installed tools can run locally.
- **Adjust the interface.** From **+ → Interface**, preview supported changes to themes, layout, and shortcuts before confirming them. These proposals cannot change app permissions or silently install code.
- **Choose a model at the top.** Configure providers in the connected Harness instance. Pocket asks the model to reply in the device language by default unless you request another one.

## Get started

1. Download the Android preview APK above, or build it from source (see below).
2. Open Pocket. Pair it with a trusted Harness host, or pick **This phone** to download the local runtime on a supported 64-bit Android device. The APK and runtime are separate downloads. Allow about 2 GB of free storage for setup.
3. Select a model. If the selected Harness instance does not have a provider configured, add one there. Do not paste API keys into chat.
4. Try: **“Create an Excel budget with three line items and a formula for the total. Attach the XLSX.”**

> Pocket is an Android preview. The 0.25.6 preview build and automated tests passed, but device compatibility is not yet established. On-device rendering is bundled in the GitHub flavor; a remote Harness uses its own tools on its host.

## Build and test

Use JDK 17+ (JDK 21 used for the preview), Android SDK 35, and Node.js 18+ to run the document-renderer tests.

```bash
./gradlew :app:assembleGithubDebug
./gradlew :app:testGithubDebugUnitTest :core:jvmTest :sharedUi:testDebugUnitTest
node --test tools/pocket/documents/test.mjs
```

The debug APK is written under `app/build/outputs/apk/github/debug/`. A build signed with a different key will not update an existing Pocket installation. Keep your API keys, local Harness profile, and signing files out of this repository.

## Credits and license

Based on [DSH Mobile](https://github.com/sorsama/deepseek-harness-mobile) by its contributors, with a different Android interface and Pocket-specific tools. The Harness runtime is developed separately by [DeepSeek](https://github.com/deepseek-ai/deepseek-harness). This is not an official DeepSeek app.

See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
