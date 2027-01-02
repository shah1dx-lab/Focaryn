package dev.focaryn.ui

/**
 * The user agreement. Pure Kotlin, no Android import, so a test can check it.
 * Plain words, not legal advice. Raise [VERSION] when the text changes: the screen is then shown again.
 */
object AgreementText {
    const val VERSION = 6
    const val COUNTDOWN_SEC = 60
    const val REPO_URL = "https://github.com/shah1dx-lab/Focaryn"

    const val TITLE = "Before you start"
    const val LEAD = "Read all of this. You can use Focaryn only if you accept it. Accept turns on when the countdown ends, " +
        "you have scrolled to the bottom and you have ticked the box."
    const val CHECK_TEXT = "I have read and understood all of this. I know that locks can be permanent and that only a " +
        "factory reset can undo them. I accept."
    const val DECLINE_NOTE = "Decline closes Focaryn. Locks that are already set stay in force."

    class Section(
        val title: String,
        val body: List<String>,
        /** Rows of (name, explanation), shown after the body. */
        val rows: List<Pair<String, String>> = emptyList(),
        /** Bullet lines, shown after the rows. */
        val bullets: List<String> = emptyList(),
    )

    /** One row per permission in the manifest: (name with its technical id, why). */
    val permissionRows: List<Pair<String, String>> = listOf(
        "Device Owner (you give it once with a command)" to
            "It is what makes locking possible. It lets Focaryn hide, remove and pause the apps you chose, protect itself " +
            "from removal, stopping and clearing, set the phone's web proxy and browser rules for blocked sites, and stop " +
            "new users, work profiles and extra certificates from being added, so that locks cannot be dodged.",
        "See installed apps (QUERY_ALL_PACKAGES)" to
            "To find the apps that match what you chose to block. The list stays on the phone.",
        "Remove apps (REQUEST_DELETE_PACKAGES)" to
            "To uninstall the apps you locked.",
        "Internet and network state (INTERNET, ACCESS_NETWORK_STATE)" to
            "To check the real time with the drand network, to look up app and site names when you type them, and to fetch " +
            "a site's logo. Section 5 lists everything that is sent.",
        "Run in the background (FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE)" to
            "To keep locks working all the time. You see a small ongoing notice while it runs.",
        "Start after a reboot (RECEIVE_BOOT_COMPLETED)" to
            "To protect you again as soon as the phone restarts.",
        "Notifications (POST_NOTIFICATIONS)" to
            "To tell you when a lock or schedule starts or ends and to warn you about problems.",
        "Ignore battery limits (REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)" to
            "So Android does not put Focaryn to sleep and pause your locks.",
        "Change secure settings (WRITE_SECURE_SETTINGS)" to
            "To switch wireless debugging off by itself after Shizuku has started, so debugging cannot be used to undo a " +
            "lock, and to keep Browser watch switched on while a site is locked. If you switch on the Google Pay pause, " +
            "also to switch downloaded accessibility services off and on again. You give it once with a command.",
        "Usage access (PACKAGE_USAGE_STATS, only for the Google Pay pause)" to
            "To see when Google Pay has been left. Focaryn reads only which app came to the front during the pause, " +
            "keeps none of it and sends nothing.",
        "Accessibility service (Browser watch, only if you switch it on)" to
            "To block your locked sites inside every browser. Android sends it events from web browsers only. It reads the " +
            "browser's address bar and buttons, skips the web page, and moves the browser away when the address is a " +
            "locked site. It also looks at small Settings boxes, only to cover Android's 'blocked by work policy' " +
            "box with Focaryn's own.",
        "Phone calls (READ_PHONE_STATE, ANSWER_PHONE_CALLS)" to
            "Only for Sleep mode: to notice a ringing call on the lock screen and to open, answer or end it. Focaryn " +
            "does not read your call list or numbers and records nothing.",
        "Shizuku access (moe.shizuku.manager.permission.API_V23)" to
            "Only to see whether Shizuku is running, so Focaryn knows when it can close wireless debugging. Focaryn does " +
            "not run commands through Shizuku.",
        "Exact alarms (SCHEDULE_EXACT_ALARM, USE_EXACT_ALARM)" to
            "So a schedule lock starts and ends at the minute you set.",
    )

    val sections: List<Section> = listOf(
        Section(
            "1. What Focaryn does",
            listOf(
                "Focaryn is a tool for your own phone. It stops you from opening apps and sites that you choose. It uses a " +
                    "special Android power called Device Owner. With it, Focaryn can hide or remove the apps you pick, pause " +
                    "apps on a schedule, block sites, and stop itself from being uninstalled, stopped or reset from inside the phone.",
                "If you turn on Browser watch, Focaryn also reads the address bar of your browsers and sends them away " +
                    "from locked sites. While a site is locked it switches Browser watch back on if something turns it off.",
                "If you turn on Sleep mode, Focaryn locks the phone at night. There is no skip button. You get a few short " +
                    "tries, incoming calls and alarms are meant to keep working, and the emergency call button stays. Only the " +
                    "phone's clock and the alarm apps you tick can ring through. When it locks, it pauses music and video; " +
                    "if something keeps playing, it pauses your other apps until the phone opens. During " +
                    "the night USB and wireless debugging are blocked, and while Sleep is on you cannot change the date or " +
                    "time or start safe mode. Phones differ: run the test first and never rely on the phone being usable " +
                    "at night.",
            ),
        ),
        Section(
            "2. Locks can be permanent",
            listOf(
                "Read this twice. A Permanent lock has no way out. A time lock cannot be made shorter. A schedule can be " +
                    "changed only on the one day you chose. If you change your mind, the only way out before a lock ends is " +
                    "to erase the phone with a factory reset, which deletes everything on it.",
                "Nobody can undo a lock for you: not the author of Focaryn, not anyone else. There is no master password and " +
                    "no back door. Focaryn never blocks a factory reset. That is the emergency exit. Back up your data before " +
                    "you lock anything important.",
                "Focaryn stays the Device Owner of the phone even when nothing is locked. It then does nothing, but Android " +
                    "does not let a Device Owner app be uninstalled, so removing Focaryn from the phone later also needs a " +
                    "factory reset.",
            ),
        ),
        Section(
            "3. You are responsible",
            listOf(
                "You choose what to lock and for how long. Do not lock anything you may need for safety, health, work, " +
                    "money or emergencies, for example a bank app, a work app, a two-factor app or a map. Your phone's " +
                    "Settings, launcher, dialer and keyboard are kept working, but other apps are not kept for you. You are " +
                    "fully responsible for what you lock and for everything that follows from it.",
                "Use Focaryn only on your own phone and only for yourself. Never set it up on someone else's phone or to " +
                    "control another person.",
            ),
        ),
        Section(
            "4. Why each permission is needed",
            listOf("Each permission, and why Focaryn asks for it:"),
            rows = permissionRows,
        ),
        Section(
            "5. Your data",
            listOf(
                "Focaryn has no account, no ads and no analytics. It does not collect your data and the author never " +
                    "receives anything. Your items, locks, log and settings stay on this phone.",
                "Focaryn does not read your messages, photos, passwords or files. Without Browser watch it cannot see your " +
                    "browsing: only requests to sites you blocked are sent to a small server on the phone itself " +
                    "(127.0.0.1); everything else goes out as normal.",
                "With Browser watch on, Focaryn reads the address shown in your browsers and compares it with your locked " +
                    "sites on the phone. Addresses are not saved and not sent anywhere. When it blocks one, the site name " +
                    "and the browser are written in the Log on this phone.",
                "Focaryn never sends your list of installed apps anywhere.",
                "The only things that leave the phone are:",
            ),
            bullets = listOf(
                "Time checks to the drand network: api.drand.sh, api2.drand.sh, api3.drand.sh, drand.cloudflare.com and " +
                    "api.drand.secureweb3.com. As a backup for plain time locks only, the date header of cloudflare.com, " +
                    "wikipedia.org or microsoft.com.",
                "The words you type in the add box, sent to F-Droid (search.f-droid.org), Aptoide (ws75.aptoide.com) and " +
                    "Wikidata (www.wikidata.org) to find names.",
                "A site's name, sent to icons.duckduckgo.com to get its logo.",
                "To get the logo of an app you added that is not installed: its package id or name, sent to Aptoide " +
                    "(ws75.aptoide.com), F-Droid (search.f-droid.org) or Google Play (play.google.com), and then the logo " +
                    "file itself is downloaded from the address they give.",
                "When someone opens a plain http page of a site you blocked, the browser is sent on to " +
                    "https://www.oggy-oggy.com (a children's cartoon site). The system rules cannot redirect pages that use " +
                    "https: the browser just cannot open them. Browser watch sends the browser to the same site.",
                "These services can see your phone's internet address, as any website would.",
            ),
        ),
        Section(
            "6. Open source",
            listOf(
                "The code of Focaryn is public, so you can read it and check every claim in this text: $REPO_URL",
                "Focaryn is free software under the GNU General Public License, version 3 (GPL-3.0). You may use, study, " +
                    "share and change it. If you give a changed copy to others, it must stay under the GPL, with its code " +
                    "and the credit. The full text is the LICENSE file in the repository.",
            ),
        ),
        Section(
            "7. It may not work on your phone",
            listOf(
                "Some phones limit Device Owner or do not allow it, for example phones that already have an account set up, " +
                    "some brands' custom Android, and some Android versions. A block may " +
                    "not work, may stop working after an update, or may behave differently on your phone.",
                "Focaryn does not promise that a lock cannot be bypassed on every device. Updates to Android or to other " +
                    "apps can also break apps you locked, or apps that depend on them.",
            ),
        ),
        Section(
            "8. No warranty, no liability",
            listOf(
                "Focaryn is free and is provided as it is, with no warranty of any kind. The author is not liable for any " +
                    "loss or damage that comes from using it, including: apps or data lost or made unreachable, a phone that " +
                    "has to be factory reset, lost access to accounts, money, work or emergency tools, a lock that does not " +
                    "work, or a lock that works when you wish it did not.",
                "If you must reset the phone to get out of a lock, that is your decision and your cost.",
            ),
        ),
        Section(
            "9. Age and changes",
            listOf(
                "You confirm you are old enough to make this decision for yourself (18 or older, or the age of adulthood " +
                    "where you live). If this text changes in a later version, you will be asked again.",
            ),
        ),
    )

    /** The whole text as one string (used by the test). */
    fun fullText(): String = buildString {
        append(TITLE).append('\n').append(LEAD).append('\n')
        for (s in sections) {
            append(s.title).append('\n')
            s.body.forEach { append(it).append('\n') }
            s.rows.forEach { append(it.first).append(": ").append(it.second).append('\n') }
            s.bullets.forEach { append(it).append('\n') }
        }
        append(CHECK_TEXT).append('\n').append(DECLINE_NOTE)
    }
}
