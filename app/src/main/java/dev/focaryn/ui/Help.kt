package dev.focaryn.ui

/**
 * The text behind every (?) dot. One map, so a unit test can check that every dot id used in the
 * screens has a text (HelpTest). Plain words, two to four sentences each.
 */
object Help {
    private val items: Map<String, Pair<String, String>> = linkedMapOf(
        "apps.add" to ("Add an app" to "Type an app name or its package. Focaryn looks it up and shows what it would block. You confirm once."),
        "sites.add" to ("Add a site" to "Type a site address or a name. Focaryn finds the domain and blocks it with all its subdomains."),
        "item.lock" to ("Lock this item" to "Locking starts the block. After that you cannot remove the item. You can only make it longer or permanent."),
        "lock.permanent" to ("Permanent lock" to "No way out except a factory reset. Use it only when you are sure."),
        "lock.date" to ("Time lock" to "Ends by itself at the time you pick. Focaryn reads the real time from the drand network, not from the phone clock."),
        "lock.drand" to ("Time lock + password" to "Focaryn makes a secret code and locks it with drand until the end. Nobody can read it before then, not even you. After the end you reveal it and type it to release the item. You can add your own passphrase too."),
        "lock.passphrase" to ("Your own passphrase" to "Adds your own passphrase on top of the code. If you forget it, only a factory reset helps."),
        "lock.import" to ("Hash from make-release.sh" to "The older way. You make the secret yourself in Termux with scripts/make-release.sh and paste only its hash here. The app never holds the code, so keep your time-locked file safe."),
        "reveal.release" to ("Reveal and release" to "Opens the page where you wait for the drand date, reveal the secret code, and type it to end this lock. Three wrong codes pause it for 10 minutes."),
        "reveal.file" to ("Save the time-locked file" to "Saves the locked code as a text file. After the date it opens in Termux with tle -d. It is useless before the date."),
        "reveal.code" to ("The secret code" to "Shown for 60 seconds. Copy it, then paste it in the code box below."),
        "add.draft" to ("Add as draft" to "Saves what is ticked as a draft. A draft blocks nothing. You choose the lock on the next screen."),
        "add.exact" to ("Block exactly what I typed" to "Skips the look-up and uses your words as they are. For a site that is the address you typed and all its subdomains."),
        "sites.extra" to ("Add another address" to "Adds one more site address to this item, for example a short link that goes to the same site."),
        "lock.extend" to ("Extend the lock" to "Moves the end later. It can never be made shorter."),
        "lock.upgrade" to ("Make it permanent" to "Turns this lock into a permanent one. It cannot be undone."),
        "lock.reveal" to ("Reveal the code" to "Works when the drand date has arrived. Shows the secret code for 60 seconds."),
        "lock.release" to ("Release" to "Ends this lock if the code is right."),
        "lock.again" to ("Lock again" to "Starts a new lock for an item that was released."),
        "sites.coverage" to ("Browser coverage" to "Shows which of your browsers really block your sites. Some browsers ignore the system rules."),
        "sites.test" to ("Test a browser" to "Opens a test page in that browser. If Focaryn sees the request, the browser is covered."),
        "sites.guard" to ("Browser guard" to "What to do with a browser that cannot block sites: nothing, warn you, or stop it from opening. While Browser watch is on, no browser is stopped."),
        "watch.what" to ("Browser watch" to "Reads the address bar of your browsers. When the address is a locked site, it sends the browser to another page or goes back. It only sees web browsers, and it does not save other addresses. A browser that hides its address bar cannot be watched."),
        "watch.on" to ("Turn on Browser watch" to "Switches on Focaryn's accessibility service. While a site is locked, Focaryn switches it back on if something turns it off. That needs the secure settings permission from Setup."),
        "watch.off" to ("Turn off Browser watch" to "Possible only while no site is locked."),
        "watch.restricted" to ("Restricted settings" to "Android 13 and newer may refuse accessibility for apps installed from a file. In App info, tap the three dots and Allow restricted settings, then try again."),
        "sites.method" to ("How sites are blocked" to "System rules plus browser policy, policy only, or off."),
        "log.filter" to ("Filter the log" to "Shows only one kind of line."),
        "log.export" to ("Export the log" to "Saves the log as a text file you can share."),
        "log.clear" to ("Clear the log" to "Deletes the log lines. Your locks stay."),
        "set.theme" to ("Theme" to "Light or Dark. The AMOLED switch makes Dark pure black, which saves battery on OLED screens."),
        "debug.mode" to ("Debugging protection" to "Off leaves debugging alone. Shizuku window closes only wireless debugging once it sees Shizuku running, or a few minutes after you open it if it does not. Always blocked stops debugging completely."),
        "debug.close" to ("Close after" to "If Focaryn never sees Shizuku, it turns wireless debugging off after this many minutes."),
        "debug.grace" to ("Wait after Shizuku starts" to "How many seconds Focaryn waits after it sees Shizuku before it turns wireless debugging off."),
        "debug.windows" to ("Windows per reboot" to "How many times per reboot wireless debugging may be opened."),
        "debug.within" to ("Time to open it" to "How long after a reboot you have to turn wireless debugging on. Default: No limit. Shizuku only needs to be opened once, so the time does not matter."),
        "perm.secure" to ("Secure settings permission" to "A one-time permission that lets Focaryn switch wireless debugging off. You give it with one adb command."),
        "perm.battery" to ("Battery" to "Stops Android from putting Focaryn to sleep, which would pause the lock."),
        "setup.owner" to ("Device owner" to "Device owner is what lets Focaryn block apps and settings. You set it once with an adb command."),
        "setup.check" to ("Check again" to "Looks at the phone again and shows which steps are done."),
        "setup.copy" to ("Copy the command" to "Copies the command so you can paste it in Termux."),
        "time.status" to ("Time check" to "Shows the last time check against drand and whether the clock is verified."),
        "item.remove" to ("Remove this draft" to "Takes the draft off the list. A locked item can never be removed."),
        "lock.schedule" to ("Schedule lock" to "Blocks the app or site from a start time to an end time on the days you pick, then lets it go. It uses the drand clock. Apps are paused, not removed. You can change it only on the change day."),
        "sched.days" to ("Days" to "The days the lock starts. If the end is earlier than the start, the lock runs into the next day."),
        "sched.times" to ("From and until" to "Locked from the first time until the second. The locked part and the free part are each at least 5 minutes."),
        "sched.changeday" to ("Change day" to "The one weekday when you may change or end this schedule. On the other six days you cannot."),
        "sched.zone" to ("Time zone" to "Saved with the schedule, so changing the phone's time zone cannot move your lock times."),
        "sched.edit" to ("Change or end" to "Works only on the change day. Make permanent works any day and turns the lock into a permanent one."),
        "health.schedule" to ("Schedules" to "How many schedule locks there are, whether the drand clock is verified (without it they stay locked), whether Android allows exact alarms (without them a change can be a few minutes late), and how many apps are paused."),
        "lock.length" to ("How long" to "Pick a length, hours and minutes (5 minutes to 24 hours), or a date and time (up to 10 years). The end is measured on the drand clock, not the phone clock."),
        "lock.confirm" to ("Confirm word" to "Type the word shown to confirm. This stops a lock from starting by accident."),
        "clock.check" to ("Check the clock" to "Asks the drand network for the real time. Needs internet. A lock can only end when this clock says so."),
        "item.rules" to ("What it blocks" to "The apps, names and keys this item matches. They cannot be changed once the item is locked."),
        "health.shizuku" to ("Shizuku status" to "Seen means Shizuku's connection reached Focaryn since the last reboot. Running now means it is connected right now. Focaryn only listens; it never uses Shizuku."),
        "health.close" to ("How wireless debugging is closed" to "Focaryn first tries a device owner call, then the secure settings permission. If neither works it shows a loud notice and you must turn it off yourself."),
        "health.test" to ("Test close method" to "Turn wireless debugging on first. This closes it now and tells you which way worked."),
        "health.notify" to ("Notifications" to "Needed for the urgent notice when Focaryn cannot close wireless debugging."),
        "health.tick" to ("Last engine pass" to "How long ago Focaryn last checked everything. It should be under 3 minutes while something is locked."),
        "health.usb" to ("USB debugging and Developer options" to "Shown only. Focaryn never changes them, so Shizuku keeps working."),
        "sites.whole" to ("Whole site or only this part" to "A site rule blocks the address and every subdomain under it. If you typed a part of a bigger site, Focaryn offers the whole site, ticked, and only that part, unticked. It cannot block one page, because an https request shows only the host."),
        "health.proxy" to ("System proxy" to "The rules file Android uses to send blocked sites to Focaryn. Green means Android reports it set. If Android does not report it back, Focaryn trusts its own record and says so."),
        "health.sink" to ("Local site blocker" to "A tiny server inside Focaryn that only this phone can reach. It answers requests for blocked sites with a block page. It never sends anything out."),
        "health.policy" to ("Browser policy" to "Browsers that read a blocklist from managed settings, such as Chrome. Whether a browser obeys it differs by browser; the coverage test shows it."),
        "health.tlock" to ("Password lock engine" to "A small built-in program that time-locks and opens the secret code with drand. The test time-locks a short sample inside the phone to check that the engine starts. Opening a code is only tried at reveal time. Nothing leaves the phone for this test. If it is not available you can still use a hash from make-release.sh."),
        "about" to ("About" to "The app name, version and build type."),
        "giveup" to ("Give up device owner" to "Removes the device owner role. Only possible when nothing is locked."),
    )

    val ids: Set<String> get() = items.keys

    fun title(id: String): String = items[id]?.first ?: "Help"

    fun text(id: String): String = items[id]?.second ?: "No help text for \"$id\" yet."
}
