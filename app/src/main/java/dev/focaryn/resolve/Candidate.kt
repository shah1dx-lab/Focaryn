package dev.focaryn.resolve

/** One app that the look-ups found for what the person typed. */
data class Candidate(
    val pkg: String,
    val name: String,
    val installed: Boolean,
    /** "Installed", "F-Droid" or "Aptoide". */
    val source: String,
    /** True when the phone needs this app (Floor / PhoneNeeds): shown, never locked. */
    val skipped: Boolean = false,
    /** A yellow warning line (Shizuku, Play services), or empty. The app can still be locked. */
    val warn: String = "",
    /** Address of the app's logo, when the look-up gave one. */
    val icon: String = "",
)

/** What the resolver found. [notes] holds one grey line per source that failed or was skipped. */
data class Resolved(val candidates: List<Candidate>, val notes: List<String>)
