@file:OptIn(ExperimentalReadiumApi::class)

package com.telpirion.compose.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.view.ActionMode
import android.view.Menu
import android.view.MenuItem
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.ericmschmidt.classicsreader.reader.AnchorSyncHelper
import com.ericmschmidt.classicsreader.reader.CompanionTarget
import com.ericmschmidt.classicsreader.reader.ReaderController
import com.ericmschmidt.classicsreader.reader.ReaderFormatting
import com.ericmschmidt.classicsreader.reader.ReaderLocation
import com.ericmschmidt.classicsreader.reader.ReadiumOpenedPublication
import com.ericmschmidt.classicsreader.reader.SelectionWordCleaner
import com.telpirion.compose.R
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.preferences.Theme
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.mediatype.MediaType
import java.lang.ref.WeakReference

internal const val EPUB_FRAGMENT_TAG_PREFIX = "epub_nav_"
private const val MENU_ID_LOOKUP = 0x524501
private const val MENU_ID_COPY = 0x524502
private const val MENU_ID_ADD_NOTE = 0x524503

/** Readium-backed [ReaderController] coordinating navigation with an attached [EpubNavigatorFragment]. */
class ReadiumNavigatorController(
    private val opened: ReadiumOpenedPublication,
) : ReaderController {

    private var fragmentRef: WeakReference<EpubNavigatorFragment>? = null
    private var isContentReady = false
    private var pendingJump: ((EpubNavigatorFragment) -> Unit)? = null
    private var pendingPreferences: EpubPreferences? = null

    private val fragment: EpubNavigatorFragment?
        get() = fragmentRef?.get()?.takeIf { it.isAdded && it.view != null }

    internal fun attach(navigatorFragment: EpubNavigatorFragment) {
        fragmentRef = WeakReference(navigatorFragment)
        isContentReady = false
        pendingPreferences?.let { prefs ->
            pendingPreferences = null
            runCatching { navigatorFragment.submitPreferences(prefs) }
        }
    }

    internal fun markContentReady(navigatorFragment: EpubNavigatorFragment) {
        if (fragmentRef?.get() !== navigatorFragment) return
        isContentReady = true
        pendingJump?.let { action ->
            pendingJump = null
            runCatching { action(navigatorFragment) }
        }
    }

    internal fun detach(navigatorFragment: EpubNavigatorFragment) {
        if (fragmentRef?.get() === navigatorFragment) {
            fragmentRef = null
            isContentReady = false
        }
    }

    fun submitPreferences(preferences: EpubPreferences) {
        val current = fragment
        if (current != null) {
            pendingPreferences = null
            runCatching { current.submitPreferences(preferences) }
        } else {
            pendingPreferences = preferences
        }
    }

    override fun goForward(animated: Boolean): Boolean =
        fragment?.goForward(animated = animated) ?: false

    override fun goBackward(animated: Boolean): Boolean =
        fragment?.goBackward(animated = animated) ?: false

    override fun goToHref(href: String, animated: Boolean): Boolean {
        val filename = href.substringBefore('#').substringAfterLast('/')
        val anchor = href.substringAfter('#', missingDelimiterValue = "").ifBlank { null }
        val locator = buildLocator(opened, filename, anchor, progression = null) ?: return false
        return dispatchJump { it.go(locator, animated = animated) }
    }

    override fun goToAnchor(chapterFilename: String, anchorId: String?, progression: Double?): Boolean {
        val locator = buildLocator(opened, chapterFilename, anchorId, progression) ?: return false
        return dispatchJump { it.go(locator, animated = false) }
    }

    override fun goToPosition(position: Int, animated: Boolean): Boolean {
        val locator = opened.locatorForPosition(position) ?: return false
        return dispatchJump { it.go(locator, animated = animated) }
    }

    override fun goToTotalProgression(progression: Double, animated: Boolean): Boolean {
        val locator = opened.locatorForTotalProgression(progression) ?: return false
        return dispatchJump { it.go(locator, animated = animated) }
    }

    override suspend fun firstVisibleAnchorId(): String? {
        val current = fragment ?: return null
        val locator = runCatching { current.firstVisibleElementLocator() }.getOrNull() ?: return null
        val cssSelector = locator.locations.otherLocations["cssSelector"] as? String
        return AnchorSyncHelper.extractAnchorId(locator.locations.fragments, cssSelector)
    }

    private fun dispatchJump(action: (EpubNavigatorFragment) -> Unit): Boolean {
        val current = fragment
        return if (current != null && isContentReady) {
            pendingJump = null
            runCatching { action(current) }.isSuccess
        } else {
            pendingJump = action
            true
        }
    }
}

internal fun toEpubPreferences(textSizeSp: Int, isDarkTheme: Boolean): EpubPreferences =
    EpubPreferences(
        fontSize = ReaderFormatting.fontSizeMultiplier(textSizeSp),
        theme = if (isDarkTheme) Theme.DARK else Theme.LIGHT,
        scroll = false,
    )

internal fun buildInitialLocator(
    opened: ReadiumOpenedPublication,
    initialLocation: ReaderLocation?,
    initialTarget: CompanionTarget?,
): Locator? {
    val rawJson = initialLocation?.rawJson
    if (!rawJson.isNullOrBlank()) {
        val parsed = runCatching { Locator.fromJSON(JSONObject(rawJson)) }.getOrNull()
        if (parsed != null) return parsed
    }
    if (initialLocation != null && initialLocation.chapterFilename.isNotBlank()) {
        return buildLocator(
            opened = opened,
            chapterFilename = initialLocation.chapterFilename,
            anchorId = initialLocation.fragment,
            progression = initialLocation.progression,
        )
    }
    if (initialTarget != null && initialTarget.chapterFilename.isNotBlank()) {
        return buildLocator(
            opened = opened,
            chapterFilename = initialTarget.chapterFilename,
            anchorId = initialTarget.anchorId,
            progression = initialTarget.progression,
        )
    }
    return null
}

private fun buildLocator(
    opened: ReadiumOpenedPublication,
    chapterFilename: String,
    anchorId: String?,
    progression: Double?,
): Locator? {
    val link = opened.findLinkByFilename(chapterFilename) ?: return null
    val base = opened.publication.locatorFromLink(link) ?: Locator(
        href = link.url(),
        mediaType = link.mediaType ?: MediaType.XHTML,
        title = link.title,
    )
    val cleanAnchor = anchorId?.trim()?.removePrefix("#")?.ifBlank { null }
    // When targeting a concrete anchor ID, omit progression so Readium scrolls to the element rather
    // than overriding it with a fractional chapter offset.
    return base.copyWithLocations(
        fragments = if (cleanAnchor != null) listOf(cleanAnchor) else emptyList(),
        progression = if (cleanAnchor != null) null else progression?.coerceIn(0.0, 1.0),
        position = null,
        totalProgression = null,
    )
}

/**
 * Embeds a Readium [EpubNavigatorFragment] inside Compose via [FragmentContainerView].
 *
 * Keeps the host activity's `fragmentFactory` untouched (`EpubNavigatorFragment.createDummyFactory()`)
 * so primary and companion translation fragments can coexist safely on screen.
 */
@Composable
fun ReadiumNavigatorHost(
    opened: ReadiumOpenedPublication,
    fragmentTag: String,
    initialLocation: ReaderLocation?,
    preferences: EpubPreferences,
    controller: ReadiumNavigatorController,
    onLocationChanged: (ReaderLocation) -> Unit,
    modifier: Modifier = Modifier,
    initialTarget: CompanionTarget? = null,
    onLookupSelection: ((String) -> Unit)? = null,
    onAddNoteSelection: ((String) -> Unit)? = null,
    onContentReady: () -> Unit = {},
) {
    if (LocalInspectionMode.current) {
        Box(modifier = modifier)
        return
    }

    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val lookupLabel = stringResource(R.string.reader_action_lookup)
    val addNoteLabel = stringResource(R.string.reader_action_add_note)
    val containerId = remember(opened, fragmentTag) { View.generateViewId() }
    var containerView by remember(opened, fragmentTag) { mutableStateOf<FragmentContainerView?>(null) }

    val latestOnLocationChanged by rememberUpdatedState(onLocationChanged)
    val latestOnLookupSelection by rememberUpdatedState(onLookupSelection)
    val latestOnAddNoteSelection by rememberUpdatedState(onAddNoteSelection)
    val latestOnContentReady by rememberUpdatedState(onContentReady)
    val latestPreferences by rememberUpdatedState(preferences)
    val latestInitialLocation by rememberUpdatedState(initialLocation)
    val latestInitialTarget by rememberUpdatedState(initialTarget)

    key(containerId) {
        AndroidView(
            modifier = modifier,
            factory = { ctx ->
                FragmentContainerView(ctx).apply { id = containerId }.also { containerView = it }
            },
            update = { view ->
                if (view.id != containerId) view.id = containerId
                if (containerView !== view) containerView = view
            },
        )
    }

    val hostContainer = containerView
    DisposableEffect(activity, opened, fragmentTag, containerId, hostContainer, controller) {
        if (activity == null || hostContainer == null) {
            return@DisposableEffect onDispose {}
        }
        val fm = activity.supportFragmentManager
        var disposed = false
        var attached = false
        var mountedFragment: EpubNavigatorFragment? = null
        var locatorJobActive = false
        var contentReadyReported = false

        val lifecycleCallbacks = object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentViewCreated(
                fragmentManager: FragmentManager,
                f: Fragment,
                v: View,
                savedInstanceState: Bundle?,
            ) {
                if (f !== mountedFragment || disposed) return
                val nav = f as EpubNavigatorFragment
                controller.attach(nav)
                if (!locatorJobActive) {
                    locatorJobActive = true
                    nav.addInputListener(DirectionalNavigationAdapter(nav))
                    nav.viewLifecycleOwner.lifecycleScope.launch {
                        nav.currentLocator.collect { locator ->
                            if (!disposed) {
                                if (!contentReadyReported) {
                                    contentReadyReported = true
                                    controller.markContentReady(nav)
                                    latestOnContentReady()
                                }
                                latestOnLocationChanged(locator.toReaderLocation())
                            }
                        }
                    }
                }
            }

            override fun onFragmentViewDestroyed(fragmentManager: FragmentManager, f: Fragment) {
                if (f === mountedFragment) {
                    locatorJobActive = false
                    controller.detach(f as EpubNavigatorFragment)
                }
            }
        }
        fm.registerFragmentLifecycleCallbacks(lifecycleCallbacks, false)

        fun mountFragment() {
            if (disposed || attached || fm.isDestroyed || !hostContainer.isAttachedToWindow) return
            attached = true
            var fragmentHolder: EpubNavigatorFragment? = null
            val actionModeCallback = if (latestOnLookupSelection != null || latestOnAddNoteSelection != null) {
                buildSelectionActionModeCallback(
                    context = activity,
                    lookupLabel = lookupLabel,
                    addNoteLabel = addNoteLabel,
                    showLookup = latestOnLookupSelection != null,
                    showAddNote = latestOnAddNoteSelection != null,
                    fragmentProvider = { fragmentHolder },
                    onLookup = { word -> latestOnLookupSelection?.invoke(word) },
                    onAddNote = { excerpt -> latestOnAddNoteSelection?.invoke(excerpt) },
                )
            } else {
                null
            }
            val initialLocator = buildInitialLocator(opened, latestInitialLocation, latestInitialTarget)
            val factory = EpubNavigatorFactory(opened.publication).createFragmentFactory(
                initialLocator = initialLocator,
                initialPreferences = latestPreferences,
                configuration = EpubNavigatorFragment.Configuration(
                    selectionActionModeCallback = actionModeCallback,
                    shouldApplyInsetsPadding = false,
                ),
            )
            val fragment = factory.instantiate(
                activity.classLoader,
                EpubNavigatorFragment::class.java.name,
            ) as EpubNavigatorFragment
            fragmentHolder = fragment
            mountedFragment = fragment

            fun buildTx() = fm.beginTransaction().apply {
                fm.findFragmentByTag(fragmentTag)?.let { existing -> remove(existing) }
                replace(containerId, fragment, fragmentTag)
            }
            try {
                buildTx().commitNowAllowingStateLoss()
            } catch (_: IllegalStateException) {
                buildTx().commitAllowingStateLoss()
            }
        }

        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                mountFragment()
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        }

        if (hostContainer.isAttachedToWindow) {
            mountFragment()
        } else {
            hostContainer.addOnAttachStateChangeListener(attachListener)
        }

        onDispose {
            disposed = true
            hostContainer.removeOnAttachStateChangeListener(attachListener)
            fm.unregisterFragmentLifecycleCallbacks(lifecycleCallbacks)
            mountedFragment?.let { controller.detach(it) }
            if (!fm.isDestroyed) {
                val target = mountedFragment ?: fm.findFragmentByTag(fragmentTag)
                if (target != null) {
                    runCatching {
                        fm.beginTransaction().remove(target).commitAllowingStateLoss()
                    }
                }
            }
            mountedFragment = null
        }
    }

    LaunchedEffect(controller, preferences) {
        controller.submitPreferences(preferences)
    }
}

private fun buildSelectionActionModeCallback(
    context: Context,
    lookupLabel: String,
    addNoteLabel: String,
    showLookup: Boolean,
    showAddNote: Boolean,
    fragmentProvider: () -> EpubNavigatorFragment?,
    onLookup: (String) -> Unit,
    onAddNote: (String) -> Unit,
): ActionMode.Callback = object : ActionMode.Callback {
    override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
        if (showLookup && menu.findItem(MENU_ID_LOOKUP) == null) {
            menu.add(Menu.NONE, MENU_ID_LOOKUP, 0, lookupLabel)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        }
        if (showAddNote && menu.findItem(MENU_ID_ADD_NOTE) == null) {
            menu.add(Menu.NONE, MENU_ID_ADD_NOTE, 1, addNoteLabel)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        }
        if (menu.findItem(android.R.id.copy) == null && menu.findItem(MENU_ID_COPY) == null) {
            menu.add(Menu.NONE, MENU_ID_COPY, 2, android.R.string.copy)
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
        }
        return true
    }

    override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean = false

    override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
        val nav = fragmentProvider() ?: return false
        return when (item.itemId) {
            MENU_ID_LOOKUP -> {
                nav.viewLifecycleOwner.lifecycleScope.launch {
                    val selected = runCatching { nav.currentSelection()?.locator?.text?.highlight }.getOrNull()
                    val word = SelectionWordCleaner.clean(selected)
                    nav.clearSelection()
                    mode.finish()
                    if (word.isNotEmpty()) onLookup(word)
                }
                true
            }

            MENU_ID_ADD_NOTE -> {
                nav.viewLifecycleOwner.lifecycleScope.launch {
                    val selected = runCatching { nav.currentSelection()?.locator?.text?.highlight }.getOrNull()
                    val excerpt = selected?.trim().orEmpty()
                    nav.clearSelection()
                    mode.finish()
                    if (excerpt.isNotEmpty()) onAddNote(excerpt)
                }
                true
            }

            MENU_ID_COPY, android.R.id.copy -> {
                nav.viewLifecycleOwner.lifecycleScope.launch {
                    val selected = runCatching { nav.currentSelection()?.locator?.text?.highlight }.getOrNull()
                    if (!selected.isNullOrBlank()) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        clipboard?.setPrimaryClip(ClipData.newPlainText("Selection", selected))
                    }
                    nav.clearSelection()
                    mode.finish()
                }
                true
            }

            else -> false
        }
    }

    override fun onDestroyActionMode(mode: ActionMode) = Unit
}

private fun Locator.toReaderLocation(): ReaderLocation {
    val cssSelector = locations.otherLocations["cssSelector"] as? String
    return ReaderLocation(
        href = href.toString(),
        title = title,
        progression = locations.progression,
        totalProgression = locations.totalProgression,
        position = locations.position,
        fragment = AnchorSyncHelper.extractAnchorId(locations.fragments, cssSelector),
        rawJson = toJSON().toString(),
    )
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
