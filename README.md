<p align="center">
  <img src="docs/img/banner.svg" alt="Focaryn: App and Site Blocker for Android. Control Your Digital Space." width="100%">
</p>

<h1 align="center">Focaryn: App &amp; Site Blocker for Android</h1>

<p align="center">
  <b>Lock the apps and websites you pick, in every browser, with locks you can't undo from inside the phone.</b><br>
  No root. No VPN. No account. No tracking.
</p>

<p align="center">
  <a href="https://github.com/shah1dx-lab/Focaryn/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/shah1dx-lab/Focaryn?color=3df2a0&label=release"></a>
  <a href="https://github.com/shah1dx-lab/Focaryn/actions/workflows/build.yml"><img alt="Build" src="https://github.com/shah1dx-lab/Focaryn/actions/workflows/build.yml/badge.svg"></a>
  <img alt="Android 11 or newer" src="https://img.shields.io/badge/Android-11%2B-3ddc84">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff">
  <img alt="No root, no VPN" src="https://img.shields.io/badge/no%20root-no%20VPN-1f2a24">
  <a href="LICENSE"><img alt="Source-available license" src="https://img.shields.io/badge/license-source--available-f0a030"></a>
  <a href="https://forcaryn.shah1dx.workers.dev/"><img alt="Website" src="https://img.shields.io/badge/website-focaryn-3df2a0"></a>
</p>

<p align="center">
  <a href="https://forcaryn.shah1dx.workers.dev/">Website</a> ·
  <a href="#install">Install</a> ·
  <a href="#what-it-does">Features</a> ·
  <a href="#how-it-works">How it works</a> ·
  <a href="#updating">Updating</a> ·
  <a href="#faq">FAQ</a> ·
  <a href="#honest-limits">Limits</a> ·
  <a href="#license">License</a>
</p>

---

## Why Focaryn

Most blockers are a promise to yourself that you can break in ten seconds: open Settings, turn off
the accessibility service, uninstall the app. Focaryn is built on a different idea. You decide
**once, when you are calm**, and the phone enforces it **when you are not**.

It does this with Android's own *Device Owner* mode, the same mechanism companies use to manage
phones. Once it is on, Focaryn can hide and remove the apps you chose, pause them on a schedule,
block the sites you chose in the browsers on your phone, and protect itself from being stopped,
cleared or uninstalled. The only way out of a lock is the way you set up when you made it.

> Use it on **your own phone**, for yourself. It is a self-control tool, not spyware: it asks for
> your agreement on first launch, shows a notification while it works, and Android's Settings
> says the phone is managed by an organization.

## What it does

| | |
|---|---|
| **Block apps** | Type a name or a package. Focaryn shows exactly which installed apps match *before* you confirm. Locked apps are hidden and uninstalled, and if they come back they go again within seconds. |
| **Block websites in every browser** | A site and all its subdomains. **Browser watch** reads the address bar and pushes a blocked site away, in Firefox and other browsers too. The system proxy and browser policy block sites as well. No VPN. |
| **Locks that mean it** | **Permanent**, **Time lock**, **Time lock + password**, and **Schedule**. Each app or site gets its own lock. A lock can only get stricter, never weaker. |
| **A clock you can't change** | Time locks run on the public [drand](https://drand.love) network clock, not on your phone's clock. Changing the date, the time or the time zone does nothing. |
| **Password you can't read** | For a time lock with a password, the code is sealed with drand time-lock encryption. Nobody, including you, can open it before the end. |
| **Daily and weekly limits** | A schedule locks chosen apps and sites between two times on chosen days, including past midnight. Apps are paused, not deleted, and keep their data. |
| **Protects itself** | Can't be uninstalled, force-stopped from Settings or have its data cleared from Settings. Re-checks itself every minute and after every reboot. |
| **Stays out of your way** | No built-in list. Nothing is blocked until you add it. A short "the phone needs it" list (Settings, phone, launcher, keyboard…) can never be locked. |
| **See everything** | Log tab with everything that happened, Health screen with a green or red row for every permission, and a help dot (?) on every action. |
| **Themes** | Light and Dark, with an AMOLED black switch. |
| **Private** | Nothing about you or your apps is collected. The exact list of network calls is [below](#privacy). |

**Typical things people lock:** social media, short-video apps, games, streaming, shopping,
gambling and betting apps, adult sites, news feeds, a browser itself, or an app store.

## How it works

```mermaid
flowchart LR
    A["You add an app or a site"] --> B{"Choose a lock"}
    B -->|Permanent| E
    B -->|"Time lock"| C["drand network clock<br/>(not your phone clock)"]
    B -->|Schedule| C
    C --> E["Focaryn as<br/>Device Owner"]
    E --> F["Apps: hidden, removed<br/>or paused"]
    E --> G["Sites: Browser watch,<br/>system proxy, browser policy"]
    G --> H["Blocked site can't be opened"]
```

- **Apps.** On every package event and on a 60 second loop, Focaryn compares the installed apps with
  your rules (package name, package prefix, app name, or signing certificate). A match is hidden
  and then silently uninstalled. Scheduled apps are suspended with Android's own suspend call.
- **Sites.** Focaryn sets a system proxy rule (a PAC file) that sends *only the blocked hosts* to a
  tiny server that listens on `127.0.0.1` and is reachable from your phone only. Every other site
  goes out directly: your normal traffic never passes through Focaryn. On Chrome-family browsers it
  also writes a browser URL blocklist.
- **Browser watch.** An accessibility service that you switch on. Android sends it events from web
  browsers only. It reads the address bar, skips the web page, and when the address is a blocked
  site it sends the browser to another page or goes back. While a site is locked, Focaryn switches
  the service back on if something turns it off (needs the second command below).
- **Time.** Locks store a drand *round number*, not a clock time. The app checks the real time with
  drand (and, for plain time locks only, the date header of a few big sites as a backup). After a
  reboot a time lock stays locked until the time was verified again.
- **Self-protection.** Uninstall and force-stop controls are disabled for Focaryn. It switches its
  own disabled components back on, and keeps a copy of its state that can survive a data wipe.
- **Debugging.** An optional "Shizuku window" lets you start [Shizuku](https://shizuku.rikka.app)
  once after a reboot and then switches wireless debugging off by itself, so debugging cannot be
  used to undo a lock.

## Install

You need an Android **11 or newer** phone that allows Device Owner, and a way to run two `adb`
commands once: a computer, or the phone itself with Termux or a Shizuku shell app over wireless
debugging.

**1. Download** `Focaryn-<version>.apk` from the
[latest release](https://github.com/shah1dx-lab/Focaryn/releases/latest) and check it:

```sh
sha256sum -c SHA256SUMS.txt
```

**2. Prepare the phone.** Android only allows Device Owner on a phone with nothing "personal"
attached yet, so first remove every account (Google, Samsung, …), any second space or work
profile, and extra users. You can add your accounts back afterwards on most phones.

**3. Install the APK** (allow "install unknown apps" for your file manager or browser).

**4. Turn on wireless debugging** (Developer options), then run once:

```sh
adb shell dpm set-device-owner dev.focaryn/dev.focaryn.AdminReceiver
adb shell pm grant dev.focaryn android.permission.WRITE_SECURE_SETTINGS
```

The second line is optional. It lets Focaryn switch wireless debugging off for you, and switch Browser
watch on (and keep it on) by itself.

**5. Open Focaryn.** Read and accept the agreement, follow **Setup** (it includes unrestricted
battery use and turning on **Browser watch**), add what you want to block, and lock it.

If Android says the accessibility setting is restricted: open Focaryn's **App info**, tap the three
dots, **Allow restricted settings**, then try again.

> **Start small.** Your first lock should be a 5 minute **Time lock** on an app you can reinstall,
> so you can see how it behaves on your phone. Becoming Device Owner is a one-way door: Android does
> not let a Device Owner app be uninstalled, so removing Focaryn from the phone later takes a
> factory reset. Permanent locks are exactly what they say. **A factory reset is always possible and
> is never blocked by Focaryn: it is your emergency exit.**

If the phone refuses `set-device-owner` (an account that cannot be removed, or some Xiaomi/HyperOS
versions), nothing is changed and Focaryn cannot run on that phone.

## Lock types

| Lock | Ends | Notes |
|---|---|---|
| **Permanent** | Never | No release at all. Only a factory reset removes it. |
| **Time lock** | At the time you pick | 1 h, 6 h, 12 h, 1 day, 7 days, 30 days, any length from 5 minutes to 24 hours, or an exact date and time up to 10 years away. Ends by itself. |
| **Time lock + password** | At the time you pick, then you type a code | The app makes a random code and seals it with drand time-lock encryption. After the end you tap *Reveal and release*, the code shows for 60 seconds, and you type it. Three wrong codes pause the screen for 10 minutes. You can add your own passphrase on top, and save the sealed file as a backup (`tle -d file` opens it after the date, anywhere). |
| **Schedule** | Locked in a window, free outside it | Pick days, a "from" and an "until" time (it may wrap past midnight), and one **change day** when the schedule can be edited or ended. Apps are *paused*, not removed. Every start and end sends a notification and is logged. |

**Rules once something is locked:** an end date can only move later, any lock can become permanent,
and nothing can be made weaker.

## What cannot be locked

Only the things the phone cannot work without: the system, Settings, system UI, the phone and
telecom apps, the permission and package installers, Focaryn itself, and the apps that currently
serve as your launcher, dialer, keyboard or WebView. Everything else can be locked, including your
browser. If you lock something other apps depend on (Google Play services, Shizuku), the preview
shows a yellow warning first.

## Updating

Updates are made to install **over** the old version, with nothing to reset or set up again.

- Every release is signed with the **same key**, so Android accepts it as an update.
- Items, locks (permanent ones too), schedules, settings, the log and the agreement you accepted
  are stored in a format that later versions must keep reading. This is checked by unit tests that
  contain real stored rows.
- Android keeps Device Owner across an update, and Focaryn restarts its protection by itself the
  moment the new version is installed. The Log shows *"Focaryn was updated to … All N items and
  settings were kept"*.
- New settings, such as a new theme, appear with a sensible default. Nothing you chose is changed.
- **From 2.2.0 to 2.3.0:** the agreement is shown once more, because it now describes Browser watch.
  Your locks stay in force the whole time. Afterwards, turn on Browser watch in the Sites tab.

How to update: open the new APK from the [Releases page](https://github.com/shah1dx-lab/Focaryn/releases)
and tap **Update**, or add this repository to [Obtainium](https://obtainium.imranr.dev) and it will
tell you when a new release is out. Do **not** uninstall first: you can't, and you don't need to.

## Privacy

Focaryn does not read your messages, files or photos, has no account and no analytics, and never
sends your list of installed apps anywhere. With Browser watch on it reads the address bar of your
browsers, on the phone only: addresses are not stored or sent, and a blocked one is noted in the Log.
Everything that leaves the phone:

| What | Where | Why |
|---|---|---|
| Time checks | `api.drand.sh`, `api2.drand.sh`, `api3.drand.sh`, `drand.cloudflare.com`, `api.drand.secureweb3.com` | The real time for time locks and schedules |
| Backup time (plain time locks only) | the date header of `cloudflare.com`, `wikipedia.org`, `microsoft.com` | When drand cannot be reached |
| The words you type in the add box | `search.f-droid.org`, `ws75.aptoide.com`, `www.wikidata.org` | Finding app and site names |
| A site's name | `icons.duckduckgo.com` | Its logo |
| The package id or name of an added app that is not installed | `ws75.aptoide.com`, `search.f-droid.org`, `play.google.com`, and the logo address they give | Its logo |
| Your browser, when it opens a blocked site (plain `http://` pages, or any page with Browser watch on) | `www.oggy-oggy.com` | Where that page is sent |

Those services can see your phone's internet address, like any website. Blocked sites are answered
by a small server on `127.0.0.1` inside the phone. The full text is the agreement inside the app.

## Honest limits

Focaryn is built to be hard to undo from inside the phone. This is what it does not do:

- **A factory reset** (or reflashing, or rooting) defeats any lock. That is deliberate.
- It blocks installs and visits. It does not block other routes to the same thing unless you list
  them too (for example Tor inside Termux, or a Tor window inside a browser).
- A copy of an app with a new package name and a new signing key gets through until you add it.
  A listed app can exist for about a second before it is removed.
- **Sites:** Browser watch works in browsers that show their address bar to Android. A browser that
  hides it, pages opened inside other apps, mirror and translate proxies, web archives and links made
  of a raw IP address can get around it. A blocked page can appear for a moment before it is pushed
  away. With Browser watch off, Firefox-family browsers are not covered.
- A running Shizuku is itself a shell on the phone. The optional debugging protection closes the
  wireless-debugging door; the rest is the Device Owner self-protection.
- Battery savers can delay timers. Setup asks for unrestricted battery use.
- Locking creates side effects: adding users, work profiles, clone and private spaces and your own
  certificates are disabled while something is locked, and Settings says the phone is managed by an
  organization.

## FAQ

**How do I block apps on Android so I can't uninstall the blocker or turn it off?**
Use a blocker that is Device Owner. A blocker that is only an accessibility service or a VPN can be
switched off and uninstalled. A Device Owner app is protected by Android itself: Focaryn can't be
uninstalled or cleared from Settings, a lock only ends the way you set it, and Focaryn switches its
Browser watch back on if it is turned off while a site is locked.

**Can I block websites on Android without a VPN and without root?**
Yes. Browser watch reads the address bar, a system proxy rule sends only the blocked hosts to a local
server on the phone, and browsers that support it get a URL blocklist. No VPN profile, no root.

**Does it block a website in every browser?**
With Browser watch on, in every browser that shows its address bar to Android, Firefox included.
Chrome also blocks by itself through browser policy. A new browser does not need to be added or
tested first.

**Can I block an app and stop myself from installing it again?**
Yes. Locked apps are removed, and every time a matching app is installed or updated Focaryn removes
it again within seconds. You can match by package name, prefix, app name or signing certificate.

**Is there an app blocker that can't be bypassed?**
Nothing on a phone is unbreakable. The honest answer for Focaryn: it can't be bypassed from inside
the phone while a lock is active, and the only exit besides the lock ending is a factory reset.

**What happens when a time lock ends?**
The items are released by themselves, at the time you chose, using the drand clock. With a password
lock you reveal the code and type it first.

**What if I change the date, the time or the time zone?**
Nothing changes. Locks use the drand network time and schedules keep the time zone they were
created in.

**Will my locks survive an update?**
Yes. See [Updating](#updating).

**Does it work on Samsung, Pixel, Xiaomi, OnePlus…?**
It needs a phone that accepts the `dpm set-device-owner` command. The install step tells you at once,
and if the phone refuses, nothing is installed or changed. Some brands, especially Xiaomi/HyperOS,
refuse.

**Is it a parental-control app?**
No. It has no accounts and no remote control, and it is not made to be put on somebody else's phone.
Use it on your own phone, for yourself.

**What is drand time-lock encryption?**
[drand](https://drand.love) is a public randomness network run by many independent organizations.
It publishes a new value on a fixed schedule, and that value is also the key that opens a time-locked
message. Nobody can open the message early, and nobody holds a master key.

**Is Focaryn open source?**
The code is public so you can read it and check every claim, but the license is *source-available*:
you may read it and use the official app, not copy, change or redistribute it. See
[License](#license).

## Build from source

Releases are built by the workflow in `.github/workflows/build.yml` (Java 17, Android SDK 34, Gradle
8.7, Kotlin 2.0.21). The license lets you build once on your own computer to check that you get the
same app as the release. It does not let you publish that build.

The release APK is signed with a key stored as the repository secrets `KEYSTORE_B64` and
`KEYSTORE_PASSWORD`. See [docs/MAINTAINING.md](docs/MAINTAINING.md).

## Security

Found a vulnerability? Please report it privately with the **Report a vulnerability** button on the
[Security tab](https://github.com/shah1dx-lab/Focaryn/security), and give some time for a fix before
you publish details. Good-faith research on your own devices is welcome.

## License

Focaryn is released under the **[Focaryn Source-Available License](LICENSE)**. In short:

- You **can** read all the code, check how it works, install and use the official release, build it
  once to verify it, and quote short excerpts in a review or bug report.
- You **cannot** copy it, change it, build on it, re-publish it or its APKs, sell it, use it to train
  AI models, or use the name and icon for something else.

This is a plain-language summary, not the license itself, and not legal advice. Third-party
components keep their own licenses: see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

<sub>Search terms: Android app blocker, website blocker for Android, block apps and websites on
Android, app blocker you can't uninstall, uninstall protection, social media blocker, distraction
blocker, digital detox, digital wellbeing, self-control app, focus app, no root no VPN blocker,
Device Owner app, drand time lock, scheduled app lock, block websites in all browsers.</sub>
