# notificationsToGrokbot

![notificationsToGrokbot icon](docs/icon.png)

Android app that forwards an SMS, or a WhatsApp / WhatsApp Business notification preview, as JSON to a Grok Bot routine webhook. It never sends, replies to, or deletes a message.

![Illustration of the flow](docs/demo.gif)

*An illustration of the flow.*

The launcher name is **notificationsToGrokbot** in English and in Hebrew. The UI follows the phone language, and there is an in-app switch: System / English / עברית. Hebrew layout is right to left. A Hebrew copy of this guide is in [README.he.md](README.he.md).

This is a **sideload-only** app. It is not on Google Play. Play’s SMS and Call Log policy does not allow an app that reads SMS this way unless it is the user’s default messaging or assistant app, and this project is neither.

## What it sends

`POST` to the URL you paste, with:

```http
Content-Type: application/json
Authorization: Bearer <the secret you pasted>
```

SMS:

```json
{"source":"sms","from":"<number>","contact":"<name or empty>","text":"<body>","at":"<ISO-8601 timestamp>"}
```

WhatsApp and WhatsApp Business:

```json
{"source":"whatsapp","from":"<notification title>","contact":"<notification title>","text":"<notification text>"}
```

Quotes, backslashes, and newlines in the text are escaped so the JSON stays valid. The app does not add a hardcoded webhook. The URL field starts empty.

## Create the Grok Bot routine

1. In Grok Bot, create a routine whose trigger is a webhook.
2. Copy the webhook URL and the secret that the routine shows you. The URL must be `https`.
3. Do not commit either value, and do not paste them into an issue.
4. Install notificationsToGrokbot and open **Connection**.
5. Paste the URL, paste the Bearer secret, and save. The secret is stored with EncryptedSharedPreferences and is not written to logcat.
6. Use **Send test**. That posts one sample event and ignores filters. Turn **Monitoring** on when you want real messages.

## Installing the APK

notificationsToGrokbot cannot be installed from Google Play. Google Play’s SMS and Call Log permissions policy allows those permissions only for the default SMS or phone app. This app is neither, so sideloading the APK is the only way.

The menu names below are stock Android 8 and newer (Pixel / AOSP). Other phones use different labels for the same screens.

1. On the phone, open the [GitHub Releases](https://github.com/kfirs/sms-whatsapp-notifications-to-grokbot/releases) page for this repository and download `notificationsToGrokbot-v1.1.1.apk`.
2. Allow installation from the app that opens the file. On Android 8 and newer this is a per-app switch, not one switch for the whole phone. Open **Settings > Apps**, then the browser or file manager (for example Chrome, or Files) **> Install unknown apps > Allow from this source**. The first time you open the APK, Android shows this prompt on its own.
3. Google Play Protect may warn **Unsafe app blocked** or **App scan recommended**. Tap **More details**, then **Install anyway**. If the screen offers **Scan app**, scan it and then install. Play Protect warns because the app is not from Google Play and because it asks for SMS and notification access. You can stop Play Protect from scanning under **Play Store > profile icon > Play Protect > Settings**, but it is better to leave scanning on and use **Install anyway**.
4. On first launch:
   - Grant the SMS permission when Android asks.
   - Grant notification access, so WhatsApp previews can be read. On stock Android: **Settings > Apps > Special app access > Notification access**, then turn notificationsToGrokbot on. Some phones put the same list under **Settings > Notifications**.
   - On Android 13 and newer, a sideloaded app cannot receive notification access until restricted settings are allowed. Open **App info** for notificationsToGrokbot, tap **⋮**, then **Allow restricted settings**. Go back and grant notification access.
   - Set battery to **Unrestricted**: **Settings > Apps > notificationsToGrokbot > App battery usage > Unrestricted**.
5. **Uninstall v1.0.0 before installing a later release.** v1.0.0 was signed with a different key, so Android will not update it in place. v1.1.1 is signed with the same key as v1.1.0 and installs over that version. Any later build signed with a different key still needs an uninstall first. The APK attached to the GitHub release is signed with a one-off key that is not in this repository. `./gradlew assembleDebug` produces a debug-signed APK instead. There is no signing keystore in git.

### Manufacturer notes

A Google Pixel needs nothing beyond the steps above. Other brands add their own blocks, and the labels change by model and software version. [dontkillmyapp.com](https://dontkillmyapp.com) lists the battery settings that stop a background app on each brand.

- **Samsung (One UI 6 and newer).** If installation is blocked, turn **Auto Blocker** off for a moment (**Settings > Security and privacy > Auto Blocker**), install the APK, then turn Auto Blocker back on. To keep the monitor from being put to sleep, also add the app under **Settings > Battery and device care > Battery > Background usage limits > Never sleeping apps**.
- **Xiaomi, Redmi, and POCO (MIUI / HyperOS).** Turn on **Autostart** for this app (the Security app, or **Settings > Apps > Manage apps > Autostart**). Set its battery saver to **No restrictions** (**Settings > Battery**, then the app, or **App battery saver**). The installer runs its own security scan before the install button is available. Wait until that scan finishes, then install.
- **OnePlus, OPPO, and realme (ColorOS / OxygenOS).** Allow **background activity** and **auto-launch** for this app (**Settings > Apps >** the app **> Battery**, or **Auto-launch**).
- **Huawei and Honor.** Open **Settings > Battery > App launch**, select the app, switch off automatic management, choose **Manage manually**, and turn on auto-launch, secondary launch, and run in background.
- **Google Pixel.** No extra steps.

## Permissions

| Permission | Why |
| --- | --- |
| SMS (`RECEIVE_SMS`) | Read an SMS as it arrives. Older threads are not read. |
| Notifications | Show the persistent “monitor is on” notification. |
| Notification access | Read WhatsApp and WhatsApp Business notification text only. |
| Contacts (optional) | Resolve a display name, and run the unknown-number, contact, group, and business filters. |
| Ignore battery optimizations | Ask Samsung not to stop the foreground service. |
| Internet | `POST` the JSON preview. |
| Foreground service | Keep a low-priority ongoing notification so the process is less likely to be killed. |
| Boot completed | Start the monitor again after reboot if you left it on. |

## Filters

Every filter is off until you turn it on. Until then, messages on an enabled channel are forwarded.

- **Channels.** SMS, WhatsApp (including WhatsApp Business), or both. Both start on.
- **Only these contacts / Block these contacts.** Pick people from the address book. Block wins if someone is on both lists. An empty allowlist, once switched on, holds every message, and the screen says so.
- **Contact groups.** Groups from the phone address book (`ContactsContract`), not WhatsApp groups. If the phone returns no groups, the controls are hidden and nothing is dropped because of them.
- **Unknown numbers.** SMS from a number that is not in your contacts, and WhatsApp when the title or sender can be matched to a name or number. Needs the contacts permission. Someone on your business list counts as business, not as unknown. If the app cannot tell, it does not drop the message.
- **Links.** `http`, `https`, and bare domains in the SMS body or the notification text.
- **Business senders.** The WhatsApp Business app, SMS from letter sender IDs or short codes of 3 to 6 digits, and a list you edit. A list match is classified as business even if another filter would also match. A business account inside regular WhatsApp counts when you add it to that list.
- **Keywords.** Any phrases you type, in any language. Matching ignores letter case.
- **WhatsApp chat type.** 1:1 or group, only when the notification itself sets that flag. If the flag is missing, the message is still forwarded.
- **Quiet hours.** The phone’s local time. You can forward only inside the window, or pause inside it. A window that crosses midnight is supported.

Each of those can be off, “do not forward”, or “only these”, except the channel switches, the contact lists, and the quiet-hours modes, which have their own on/off controls. The status screen shows which restrictions are on, and each recent row shows the categories that matched.

## Remove notification after forwarding

Optional, **off by default**, and switched on only by you on the Filters screen (**Remove notification after forwarding**). Phones that update from an earlier version keep it off too. When it is on, a WhatsApp notification is dismissed only after every message in it was forwarded with HTTP 2xx. The default SMS app's notification is dismissed only when each of its lines matches an SMS this app forwarded from the same sender; a line that the notification cut off with "…" has to be long, match exactly one forwarded message, and leave nothing but non-digit text hidden. Held, filtered, or failed messages keep their notification. The messages themselves stay in WhatsApp and in your messaging app.

## Battery

On stock Android, set this app to Unrestricted, as described in [Installing the APK](#installing-the-apk). Samsung, Xiaomi, OPPO, realme, and Huawei phones need the extra switches in the manufacturer notes there. [dontkillmyapp.com](https://dontkillmyapp.com) has the same list by brand. A persistent notification stays up while monitoring is on.

## Limitations

- WhatsApp coverage is the notification preview only. Muted chats, and any chat that does not post a notification, do not appear.
- The app does not use an unofficial WhatsApp API, does not read WhatsApp’s database, and does not use an accessibility service.
- RCS chats often never arrive as SMS. Those messages are not seen.
- Identical notification updates from the same chat inside a short window are sent once.

## Build from source

| Tool | Version |
| --- | --- |
| JDK | 17 |
| Gradle | 8.11.1 (wrapper) |
| Android Gradle Plugin | 8.8.2 |
| Kotlin | 2.1.10 |
| compileSdk / targetSdk | 35 |
| minSdk | 28 |
| Build-tools | 35.0.0 |

```bash
export ANDROID_HOME="$HOME/android-sdk"
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is `app/build/outputs/apk/debug/app-debug.apk`.

A release APK is signed only when you point Gradle at a keystore that stays outside the repo:

```bash
export RELEASE_STORE_FILE="/path/to/release.jks"
export RELEASE_STORE_PASSWORD="..."
export RELEASE_KEY_ALIAS="release"
export RELEASE_KEY_PASSWORD="..."
./gradlew assembleRelease
```

Do not commit that keystore or those passwords.

GitHub Actions (`.github/workflows/ci.yml`) runs the unit tests and builds a debug APK on every push and pull request. It does not have a signing secret.

## Privacy

No analytics, no ads, and no third-party trackers. Message previews are sent only to the webhook URL you enter. The Bearer secret is stored in EncryptedSharedPreferences. App data is excluded from cloud backup.

## License

[MIT](LICENSE). Copyright 2026 Kfir Sasson.
