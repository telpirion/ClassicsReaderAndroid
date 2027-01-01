package com.ericmschmidt.classicsreader.reader

import kotlinx.serialization.Serializable

/**
 * Independently toggleable panels in wide Desktop workspaces and future Android XR (Phase 8)
 * spatial layouts.
 */
@Serializable
enum class WorkspacePanel {
    SOURCE,
    TRANSLATION,
    TOC,
    DICTIONARY,
    GRAMMAR,
    NOTES,
}

/**
 * Platform-neutral multi-panel workspace state shared between Desktop split panes and future
 * Android XR spatial panels (`Subspace` + `SpatialPanel` + `Orbiter`).
 */
@Serializable
data class ReaderWorkspaceState(
    val activeWorkId: String = "",
    val activeIsTranslation: Boolean = false,
    val visiblePanels: Set<WorkspacePanel> = setOf(WorkspacePanel.SOURCE),
) {
    fun togglePanel(panel: WorkspacePanel): ReaderWorkspaceState {
        if (panel == WorkspacePanel.SOURCE) return this
        val next = if (panel in visiblePanels) visiblePanels - panel else visiblePanels + panel
        return copy(visiblePanels = next)
    }

    fun openPanel(panel: WorkspacePanel): ReaderWorkspaceState =
        copy(visiblePanels = visiblePanels + panel)

    fun closePanel(panel: WorkspacePanel): ReaderWorkspaceState =
        if (panel == WorkspacePanel.SOURCE) this else copy(visiblePanels = visiblePanels - panel)

    fun isVisible(panel: WorkspacePanel): Boolean = panel in visiblePanels
}
