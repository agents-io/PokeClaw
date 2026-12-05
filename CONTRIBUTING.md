# Contributing to PokeClaw

PRs are welcome. I maintain PokeClaw on my own, so small, focused PRs that come with a clear description get reviewed fastest.

## What's most useful

- Bug fixes for the runtime: local model loading, LiteRT-LM sessions, accessibility service, foreground service, notifications, storage, install and signing.
- Fixes for a specific phone or Android version. Please say which device you tested on.
- Small, generic improvements to tools, skills or the QA harness.

For a new feature, or anything that changes how tasks run, open an issue first so we can agree on the approach before you write the code. PokeClaw is meant to be a generic phone-agent harness (see [Product Direction](README.md#product-direction)), so one-off flows for a single app or a single demo usually won't be merged.

## Things I look for in review

- **The phone only acts when the owner asked it to.** A feature that lets a message, notification or another app trigger actions on the phone must be off by default and need an explicit opt-in.
- **Nothing slow runs on the main thread.** Model calls, waits and file I/O belong on a background thread.
- **Failures are visible.** Log every decision and error with `XLog` (see the logging section in [CLAUDE.md](CLAUDE.md)), and show the user a message instead of failing silently.
- **One change per PR.** Please don't open a PR from a branch that also carries your own fork's branding, CI or notes.

## Build and test

You need JDK 17 and the Android SDK.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

If your change touches a user flow, run it on a real phone and describe in the PR what you did and what you saw. If you can, add the steps to [QA_CHECKLIST.md](QA_CHECKLIST.md).

## Opening the PR

In the description, cover:

- what was broken or missing, plus logs or a stack trace if you have them
- what you changed
- how you tested it: device, Android version, local or cloud model

CI from forks waits for maintainer approval before it runs, so don't worry if checks show as pending for a while.

## CLA

The first time you open a PR, the CLA bot will ask you to sign the [Contributor License Agreement](CLA.md). To sign, add this comment to the PR:

```
I have read the CLA and I agree
```
