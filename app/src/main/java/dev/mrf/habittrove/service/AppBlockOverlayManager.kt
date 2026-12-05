package dev.mrf.habittrove.service

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import dev.mrf.habittrove.ui.components.AppBlockedOverlay
import dev.mrf.habittrove.ui.theme.HabitTroveTheme

class AppBlockOverlayManager(
    private val service: AccessibilityService,
) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var viewModelStore: ViewModelStore? = null

    var currentPackage: String? = null
        private set

    val isShowing: Boolean
        get() = composeView != null

    fun show(info: BlockedAppInfo, onClose: () -> Unit) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { show(info, onClose) }
            return
        }
        if (composeView != null && currentPackage == info.packageName) return
        hide(animated = false)

        val owner = OverlayLifecycleOwner()
        val store = ViewModelStore()
        owner.restore(null)
        owner.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)

        val view = ComposeView(service).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setViewTreeViewModelStoreOwner(object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = store
            })
            setContent {
                HabitTroveTheme(
                    darkTheme = info.darkTheme,
                    dynamicColor = info.dynamicColor,
                ) {
                    AppBlockedOverlay(info = info) {
                        hide(animated = false)
                        onClose()
                    }
                }
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.FILL
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setFitInsetsTypes(0)
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        try {
            windowManager.addView(view, params)
            composeView = view
            lifecycleOwner = owner
            viewModelStore = store
            currentPackage = info.packageName
            owner.handleLifecycleEvent(Lifecycle.Event.ON_START)
            owner.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        } catch (_: Exception) {
            currentPackage = null
            composeView = null
            lifecycleOwner = null
            viewModelStore = null
            runCatching { view.disposeComposition() }
            runCatching {
                owner.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                owner.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                owner.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            }
        }
    }

    fun hide(animated: Boolean = true) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { hide(animated) }
            return
        }
        val view = composeView ?: return
        val owner = lifecycleOwner
        val store = viewModelStore
        composeView = null
        lifecycleOwner = null
        viewModelStore = null
        currentPackage = null

        if (animated) {
            view.animate()
                .alpha(0f)
                .setDuration(140)
                .withLayer()
                .withEndAction { removeView(view, owner, store) }
                .start()
        } else {
            removeView(view, owner, store)
        }
    }

    private fun removeView(
        view: ComposeView,
        owner: OverlayLifecycleOwner?,
        store: ViewModelStore?,
    ) {
        try {
            owner?.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
            owner?.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
            owner?.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
            view.disposeComposition()
            windowManager.removeViewImmediate(view)
            store?.clear()
        } catch (_: Exception) {
        }
    }

    fun destroy() {
        hide(animated = false)
    }

    private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val lifecycleRegistry = LifecycleRegistry(this)
        private val savedStateRegistryController = SavedStateRegistryController.create(this)

        override val lifecycle: Lifecycle = lifecycleRegistry
        override val savedStateRegistry: SavedStateRegistry =
            savedStateRegistryController.savedStateRegistry

        fun restore(savedState: Bundle?) {
            savedStateRegistryController.performRestore(savedState)
        }

        fun handleLifecycleEvent(event: Lifecycle.Event) {
            lifecycleRegistry.handleLifecycleEvent(event)
        }
    }
}
