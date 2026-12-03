# Changelog

## Unreleased

- "Remove notification after forwarding" is now off by default, also for settings saved by an older version.
- An SMS notification is dismissed only when its sender matches the forwarded SMS. A line cut off with "…" must be at least 24 characters, match exactly one forwarded message from that sender, and hide no digits.
- Per-chat state and its lock are trimmed together, and only while that chat's lock is held.

## 1.3.0

- WhatsApp group names are collected from notifications (also for held messages) into a list on the Filters screen. Each group can be marked Forward or Block, with modes Off, Block selected and Only selected. Direct chats are unaffected.
- Address-book group chips are no longer duplicated per account.

## 1.2.1

- WhatsApp group messages carry the group name: the payload gains `group`, `sender` and `chat` (`from` and `contact` are unchanged).
- The webhook secret and URL are cleaned of spaces, line breaks and a pasted "Bearer " prefix.
- Send test and the log show the HTTP status and the start of the response body.

## 1.2.0

- Optional "Remove notification after forwarding" (opt-in, off by default, also for settings saved by an older version): dismisses a WhatsApp or SMS notification only after every message in it was forwarded with HTTP 2xx. All new lines of a busy chat are forwarded, not only the last one.

## 1.1.1

- Thinner arrow in the app icon.
- README demo GIF.
- Signed with the same key as v1.1.0, so that version updates in place. Uninstall v1.0.0 first if it is still installed.

## 1.1.0

- New app icon.
- Uninstall v1.0.0 before installing v1.1.0. This build is signed with a different key, so it will not install over v1.0.0.

## 1.0.0

First public release of notificationsToGrokbot.

- Forwards incoming SMS and WhatsApp or WhatsApp Business notification previews as JSON to a webhook URL the user pastes.
- Does not send, reply to, or delete messages.
- English and Hebrew UI, with a System / English / עברית switch and right-to-left layout for Hebrew.
- Optional filters: channels, contacts, address-book groups, unknown numbers, links, business senders, keywords, WhatsApp chat type, and quiet hours. Every filter is off until the user turns it on.
- Bearer secret stored in EncryptedSharedPreferences. The webhook URL is empty until the user pastes one.
- Sideload APK only. Not published on Google Play.
