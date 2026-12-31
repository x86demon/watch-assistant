# Watch Assistant

**Ask an AI by voice from your Redmi Watch 4, and read the answer on the watch.**

The watch has an Alexa screen, but Alexa does not work in every region. Watch Assistant is an Android app that answers in its place: it takes your question from the watch, turns it into text on the phone and asks Google Gemini.

Free and open source. No account with us, no ads, no tracking.

![Setup, ready for a question, answers, and listening in dark colours](docs/images/app.png)

> **This is an alpha version for testers.** It has been used on one Redmi Watch 4 with one phone. Please read [What to expect](#what-to-expect) first.

## How it works

1. Open **Alexa** on the watch and speak. You do not touch the phone.
2. The phone turns your voice into text by itself, without internet.
3. The text goes to Gemini with your own key.
4. The answer appears on the watch, usually 2 to 5 seconds after your last word.

You can ask on: it remembers the last four questions for ten minutes.

## What you need

- A **Redmi Watch 4** that is paired with your phone in Mi Fitness. Other watches and bands do not work.
- A phone with **Android 12 or newer** and a 64-bit ARM processor.
- The **key of your watch**. [How to get it](docs/guide.md#2-get-the-key-of-your-watch)
- Your own **Gemini API key**. [How to get it](docs/guide.md#3-get-a-gemini-key)
- You must be **18 or older**. Google asks this of everyone who uses the Gemini API.

> **In the European Economic Area, Switzerland and the United Kingdom,** [Google's terms](https://ai.google.dev/gemini-api/terms) allow apps like this one only with its paid service. Use a key of a project with billing turned on. The prices are on [Google's page](https://ai.google.dev/gemini-api/docs/pricing).

## Get started

1. Install the APK from [Releases](../../releases).
2. Follow the four steps in the app.
3. Turn the assistant on, open Alexa on the watch and ask.

The [guide](docs/guide.md) explains every step and what to do when something goes wrong.

## What to expect

- **One app at a time.** The watch talks to one app only. While the assistant is on, Mi Fitness cannot sync, and Gadgetbridge or BandNav must not be connected to the watch. Two apps that both want the watch throw each other out again and again.
- **No internet search.** Gemini answers from what it has learned, so it does not know news, weather or recent events, and an answer can be outdated or wrong.
- **English, Ukrainian and Russian.** English is on at the start. Turn on the others in Settings.
- **Text only.** The watch shows the answer, it does not read it aloud.
- **Battery use is not measured yet.**

## Privacy

- Your voice stays on the phone and is not stored.
- The text of your question, and of the last four with their answers, goes to Google with your own key. With Google's unpaid service, Google may use it to improve its products, so ask nothing private.
- Both keys are stored encrypted on the phone.
- Answers stay in memory until the app closes.

## Help the test

Open an [issue](../../issues) and tell what worked and what did not. In the app, **Settings**, **Report a problem** makes a report without your keys, questions and answers. Read it before you post it.

**Never post the key of your watch or your Gemini key.**

Useful to know: your phone and Android version, the firmware version of the watch, how well it understands you, and how the battery of the watch and the phone does.

## Build

You need Linux, Java 17 or newer, Android SDK 36, the Android NDK r28c, Rust, CMake, GCC and Git.

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
export ANDROID_NDK_HOME=/path/to/android-ndk-r28c JAVA_HOME=/path/to/jdk
native/get.sh             # TinyASR, Opus and the speech models
native/build.sh host      # for the tests
native/build.sh android   # for the phone
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

The tests with a real recording of the watch are skipped, because the recording is private. The tests also draw the screens of the app into `app/build/shots`.

| Folder | Content |
|---|---|
| `app/` | The Android app |
| `native/` | The speech library: TinyASR and Opus for Kotlin |
| `docs/` | The guide and pictures |

## Licence and credits

Watch Assistant is licensed under the [GNU AGPL 3.0](LICENSE). The connection to the watch was written after studying [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), which has the same licence. Many thanks to its authors.

Speech recognition by [TinyASR](https://github.com/dkaraush/tinyasr). All sources: [NOTICE](NOTICE.md).

Watch Assistant is not made, supported or approved by Xiaomi, Amazon or Google. Their names belong to their owners.
