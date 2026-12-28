# FingerprintIQ for Android

[FingerprintIQ](https://fingerprintiq.com) recognises people who come back to your app and finds bots, emulators and altered apps. Call `identify()` at a moment that matters, such as a signup, and check the visit on your server.

Needs Android 6.0 (API 23) and Java or Kotlin 2.1 or newer. It has no dependencies except the Kotlin standard library.

Links: [Guide](https://docs.fingerprintiq.com/guides/mobile-apps) · [Issues](https://github.com/fingerprintiq/fingerprintiq-android/issues)

## Install

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

// app/build.gradle.kts
dependencies {
    implementation("com.github.fingerprintiq:fingerprintiq-android:0.1.0")
}
```

## Set up

1. In the [dashboard](https://fingerprintiq.com), open **API Keys** and create a public key.
2. Under **Where it works**, enter your app's package name, such as `com.example.shop`. If your debug build has another package name, add that one too.

Without the package name the server answers 403, and the message says which one is missing.

## Use

```kotlin
val fingerprint = FingerprintIQ(context, apiKey = "fiq_live_...")

val visit = fingerprint.identify(tag = mapOf("screen" to "signup"), linkedId = "user_123")
api.signUp(email, visit.requestId)
```

Make one `FingerprintIQ` and keep it. `identify()` is a suspend function and never blocks the main thread. When it fails it throws a `FingerprintIQException` with the server's text and `status`. Let people go on without a visit then, and ask them for more proof:

```kotlin
val requestId = try {
    fingerprint.identify().requestId
} catch (error: FingerprintIQException) {
    null
}
```

From Java, or without coroutines, pass a callback. It runs on the main thread.

```java
fingerprint.identify((visit, error) -> {
    signUp(email, visit == null ? null : visit.getRequestId());
});
```

| Option | Default | |
|---|---|---|
| `endpoint` | `https://fingerprintiq.com` | The server that receives the visits |
| `persistence` | `AUTO` | Whether to keep a visitor token. See [Consent](#consent) |
| `timeoutMs` | `10000` | How long a call may take in all, the second try included |

Only `requestId`, `visitorId` and `timestamp` are always there. Everything else can be null, for example when your key is set to answer with IDs only. `visit.json` is the answer as it arrived.

## Check the visit on your server

Somebody who alters your app can also fake the answer it gets. Do not decide anything in the app. Send the `requestId` to your server and read the visit there, with your secret key:

```typescript
import { checkVisit } from '@fingerprintiq/server';

const { isBlocked, needsProof } = await checkVisit(requestId, { secretKey, use: 'signup' });
```

In other languages, call `GET https://fingerprintiq.com/v1/events/:requestId`. [Server-side verification](https://docs.fingerprintiq.com/guides/server-side) has examples.

## What is sent

| What | Example |
|---|---|
| Package name, version and version code | `com.example.shop`, `2.4.0`, `311` |
| Version of this SDK | `0.1.0` |
| Phone model, Android version, and whether it is a tablet | `Google Pixel 11`, `17`, no |
| `ANDROID_ID` | `3f2a9c1b7e5d4806` |
| Time zone | `Europe/Berlin` |
| Four answers of yes or no | Emulator, root, hooking tools, debugger. An emulator is not also called rooted |
| The visitor token, if there is one | |
| The `tag` and `linkedId` that you pass | |

As with every request, we also see the IP address. From it we work out the city and the network.

`ANDROID_ID` stays the same when somebody deletes your app and installs it again. From Android 8 on it is different in every app, and in a debug build that is signed with another key. We store only a hash of it, made with a secret key.

The SDK asks for no permission except `INTERNET`. It does not read the advertising ID, the location, contacts, or which apps are installed.

## Consent

`persistence` decides about the visitor token, a file in your app that backups leave out:

- `AUTO` keeps it, except where people must be asked first, such as in the EU and the UK. Our server decides that by country.
- `ALWAYS` keeps it everywhere. Use it once the person has agreed.
- `NEVER` keeps none, and deletes the one kept earlier.

`ANDROID_ID` is sent with every setting. If you need consent for that too, call `identify()` only after the person has agreed. Ask your lawyer, because the rules also cover reading from a device. [Privacy and GDPR](https://docs.fingerprintiq.com/guides/gdpr) lists what we store.

## Data safety form in the Play Console

These answers cover this SDK only. Add what the rest of your app does.

| Question | Answer |
|---|---|
| Does your app collect or share user data? | Yes |
| Is it encrypted in transit? | Yes |
| Can users ask for deletion? | Yes, if you offer it. Your server can call [`DELETE /v1/visitors/:visitorId`](https://docs.fingerprintiq.com/api/delete-visitor) |
| **Location: approximate location** | Collected, because we work it out from the IP address |
| **Device or other IDs** | Collected: `ANDROID_ID` and the visitor token |
| **Personal info: user IDs** | Collected, only if you pass `linkedId` |

For each of them:

| Question | Answer |
|---|---|
| Shared? | No. We process it for you |
| Processed ephemerally? | No |
| Required or optional? | Required. Optional, if you call `identify()` only for people who agreed |
| Purpose | Fraud prevention, security, and compliance |

If you put personal data in `tag`, declare that as well.

## Contributing

This repo is a read-only mirror of our own. Please [open an issue](https://github.com/fingerprintiq/fingerprintiq-android/issues) instead of a pull request.

## License

MIT
