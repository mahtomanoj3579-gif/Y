package com.bypassgaming.instareload

/** In-memory flag so MainActivity (e.g. opened from the notification) can't skip the password screen. */
object Session {
    @Volatile
    var unlocked = false
}
