package com.quickedge

/** Root is used whenever it is available; otherwise the app runs in the limited no-root mode. */
object Privileges {
    /** Optimistic until the first check finishes. */
    @Volatile var root = true

    fun detect() {
        Thread { root = Root.hasRoot() }.start()
    }
}
