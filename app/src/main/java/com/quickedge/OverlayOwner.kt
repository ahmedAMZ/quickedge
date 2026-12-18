package com.quickedge

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner

/** Lets a ComposeView live in a plain overlay window (no Activity). */
class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lr = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    override val viewModelStore = ViewModelStore()
    override val lifecycle: Lifecycle get() = lr
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry

    init {
        ssc.performAttach()
        ssc.performRestore(null)
        lr.currentState = Lifecycle.State.CREATED
    }

    fun resume() { lr.currentState = Lifecycle.State.RESUMED }

    fun destroy() {
        lr.currentState = Lifecycle.State.DESTROYED
        viewModelStore.clear()
    }
}
