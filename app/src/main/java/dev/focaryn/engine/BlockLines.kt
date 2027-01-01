package dev.focaryn.engine

/** The line shown instead of "contact your IT admin". It changes from day to day. */
object BlockLines {
    val ALL = listOf("This app is blocked.", "You blocked this for a reason.", "Not time yet.")

    fun today(): String = ALL[((System.currentTimeMillis() / 86_400_000L) % ALL.size).toInt()]
}
