# Guide

- [1. Install the app](#1-install-the-app)
- [2. Get the key of your watch](#2-get-the-key-of-your-watch)
- [3. Get a Gemini key](#3-get-a-gemini-key)
- [4. Make room for the assistant](#4-make-room-for-the-assistant)
- [5. Ask](#5-ask)
- [If something goes wrong](#if-something-goes-wrong)
- [Go back to Mi Fitness](#go-back-to-mi-fitness)

## 1. Install the app

1. Download the APK from [Releases](https://github.com/x86demon/watch-assistant/releases). You need Android 12 or newer.
2. Open it. Android asks you to allow installing from this source.
3. Google Play Protect may warn you, because the app does not come from the Play Store. Install it only if you trust this repository, or [build it yourself](../README.md#build).

Your watch must already be paired with this phone in Mi Fitness.

## 2. Get the key of your watch

The watch talks only to an app that knows its key. Mi Fitness makes the key when it pairs the watch.

The Gadgetbridge page [Xiaomi and Huami server pairing](https://gadgetbridge.org/basics/pairing/huami-xiaomi-server/) describes the ways to get it. For a watch paired with Mi Fitness these two apply:

- **Xiaomi Cloud Tokens Extractor**, a tool on the computer. You enter your Xiaomi account in it, so read about it first and decide if you trust it.
- **The log files of Mi Fitness.** The key may be written there. This does not work with every version.

The key has 32 characters, 0-9 and a-f. Keep it private: with it another app can control your watch.

**Do not reset the watch or pair it again.** That makes a new key.

## 3. Get a Gemini key

1. Open [Google AI Studio](https://aistudio.google.com/apikey) and sign in with your Google account.
2. Create an API key and copy it.
3. Paste it in the app. The app tries it once before saving it.

**In the European Economic Area, Switzerland and the United Kingdom,** [Google's terms](https://ai.google.dev/gemini-api/terms) allow apps like this one only with the paid service. Turn on billing for the project of your key in AI Studio.

## 4. Make room for the assistant

Only one app can use the watch at a time.

1. **Mi Fitness:** in the Android settings open **Apps**, choose Mi Fitness and press **Force stop**. The app has a button that opens this page.
2. **Gadgetbridge or BandNav:** disconnect the watch there.
3. Let Watch Assistant run in the background when the app asks. Otherwise Android may stop it while the phone is locked.
4. **Xiaomi phones:** in the app settings open **Battery saver** and choose **No restrictions**.

## 5. Ask

1. Press **Turn on** and wait for **Ready for a question**.
2. Open **Alexa** on the watch and speak. It stops listening by itself after your last word.
3. Read the answer on the watch. The app shows it too.

In **Settings** you choose your languages and longer answers. With fewer languages the app mistakes one for another less often.

## If something goes wrong

| What you see | What to do |
|---|---|
| **Mi Fitness has the watch** | Force stop Mi Fitness, then come back to the app |
| The connection comes and goes | Another app wants the watch too. Disconnect the watch in Gadgetbridge or BandNav, or force stop that app |
| The watch does not answer | Bring it near the phone and check that Bluetooth is on |
| It hears the wrong words | Speak close to the watch, and turn off the languages that you do not use |
| It stops after a while | Check step 4, above all the battery settings |
| The answer is outdated | The assistant has no internet search and does not know recent events |

Still stuck? In the app open **Settings**, **Report a problem**, read the report, and add it to an [issue](https://github.com/x86demon/watch-assistant/issues). **Never post your keys.**

## Go back to Mi Fitness

Press **Turn off** in Watch Assistant and open Mi Fitness. It connects and syncs as before.
