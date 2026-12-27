# Checking a release on a phone

The unit tests cover the rules, parsers, clock maths, the stored formats and the redirect reply.
Everything that touches Android itself (Device Owner calls, the system proxy, services, alarms) has
to be checked on a real phone. Use a phone you can factory reset, and start with short locks.

## First install

| # | Do this | You should see |
|---|---|---|
| 1 | Install the APK, run `dpm set-device-owner dev.focaryn/dev.focaryn.AdminReceiver` | "Success" and Setup in the app |
| 2 | Open the app | The agreement. Accept is off for 60 seconds, then needs a scroll to the end and the tick box |
| 3 | Add a test app you can reinstall. Lock it with a 5 minute Time lock | It disappears from the phone. The Log says hidden, uninstalled, verified |
| 4 | Install it again during the lock | It is removed again within seconds |
| 5 | Wait for the end | The lock ends by itself with a notice |
| 6 | Add "settings" as a draft | The preview says it is kept because the phone needs it |

## Sites

| # | Do this | You should see |
|---|---|---|
| 7 | Add a test site. Open `https://` and then `http://` versions in Chrome | https: the browser's own error. http: you are sent to `https://www.oggy-oggy.com` |
| 8 | Open Coverage and test your browsers | Each browser shows covered or not covered |
| 9 | Use a bank app, a video app and a chat app | Normal speed, nothing blocked |

## Schedule

| # | Do this | You should see |
|---|---|---|
| 10 | Schedule a test app from 3 minutes ahead to 6 minutes ahead, change day = today | Free now, paused on the minute with a notice, open again on the minute |
| 11 | While it is paused, set the phone's time zone 5 hours ahead | Still paused |

## Attacks from a Shizuku shell

| # | Command | You should see |
|---|---|---|
| 12 | `am force-stop dev.focaryn` with an item locked | The Log says Focaryn was revived within about a minute |
| 13 | `pm clear dev.focaryn` | Refused |
| 14 | `pm disable dev.focaryn/dev.focaryn.AdminReceiver` | Refused, or switched back on at the next check |

## Updating (new in 2.2.0)

Run these with the **old** version installed and a few things locked: one app, one site, one
Time lock, one Schedule, and one Permanent lock on a throwaway app.

| # | Do this | You should see |
|---|---|---|
| 15 | Install the new APK over the old one (tap Update) | "App updated", no error |
| 16 | Open Focaryn | No agreement screen again, same items, same lock types and end times |
| 17 | Open the Log | "Focaryn was updated to … All N items and settings were kept" |
| 18 | Open Health | Device Owner still active, all rows as before |
| 19 | Open the blocked site, check the locked app | Still blocked |
| 20 | Change the theme, update again | The theme and every other setting are as they were |

If an update says "App not installed", the signing key or `versionCode` is wrong: the new APK was
not built with the saved key, or its `versionCode` is not higher.
