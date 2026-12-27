// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

internal const val MAX_PINS = 12
internal const val MAX_SPACES = 64
internal const val MAX_FOLDERS = 500
internal const val MAX_FOLDER_DEPTH = 16
internal const val MAX_WEB_TABS = 5000

data class Session(
    val schema: Int = 1,
    val spaces: List<Space> = listOf(Space()),
    val activeId: String = spaces.first().id,
    val settings: Preferences = Preferences(),
    val onboarded: Boolean = false,
    val showingPage: Boolean = false,
) {
    val active get() = spaces.find { it.id == activeId } ?: spaces.first()
    val orderedSpaces get() = spaces.filter { it.parentId == null }.flatMap { parent ->
        listOf(parent) + spaces.filter { it.parentId == parent.id }
    }
    fun change(id: String, edit: (Space) -> Space): Session =
        copy(spaces = spaces.map { if (it.id == id) edit(it) else it })
    fun addSpace(parent: String? = null): Session {
        val parentId = spaces.find { it.id == parent }?.profileId
        val index = spaces.count { it.parentId == parentId }
        val name = if (parentId == null) "Space ${index + 1}" else "Sub-Space ${index + 1}"
        val look = if (active.privateMode) privateLook else templates[listOf(0,13,10,7)[index % 4]]
        val next = if (active.privateMode) Space(name = name, parentId = parentId, look = look,
            privateMode = true, saveHistory = false, engine = settings.privateEngine, cleanup = Cleanup.Never)
        else Space(name = name, parentId = parentId, look = look)
        return copy(spaces = spaces + next, activeId = next.id, showingPage = false)
    }
    fun moveSpace(id: String, delta: Int): Session {
        val space = spaces.find { it.id == id } ?: return this
        val siblings = spaces.filter { it.parentId == space.parentId }
        val other = siblings.getOrNull(siblings.indexOf(space) + delta) ?: return this
        return copy(spaces = spaces.map { when (it.id) { id -> other; other.id -> space; else -> it } })
    }
    fun deleteSpace(id: String): Session {
        val next = spaces.filterNot { it.id == id || it.parentId == id }
        if (next.isEmpty()) return this
        val keepActive = next.any { it.id == activeId }
        return copy(spaces = next, activeId = if (keepActive) activeId else next.first().id,
            showingPage = keepActive && showingPage, settings = settings.copy(
                routes = settings.routes.filter { rule -> next.any { it.id == rule.spaceId } },
                startupSpace = settings.startupSpace?.takeIf { target -> next.any { it.id == target } }
            ))
    }
    fun moveTab(id: String, to: String): Session {
        val tab = active.tab(id) ?: return this
        if (active.id == to || spaces.none { it.id == to }) return this
        return change(active.id) { it.remove(setOf(id), archiveTabs = false) }
            .change(to) { it.add(tab.copy(folderId = null, splitId = null, splitWeight = null), select = false) }
    }

    fun resolve(input: String): String? {
        val site = settings.provider(input)
        if (site != null && input.trim().contains(' ')) return site.search(input.trim().substringAfter(' '))
        return Address.fromInput(input, active.engine ?: settings.engine,
            if (active.engine == null) settings.custom?.template else null)
    }

    companion object {
        fun privateSession(settings: Preferences): Session = Session(
            spaces = listOf(Space(name = "Private", look = privateLook, privateMode = true, saveHistory = false,
                engine = settings.privateEngine, cleanup = Cleanup.Never)),
            settings = settings.copy(saveHistory = false, autofill = false, routes = emptyList(), thirdPartyCookies = false,
                showSuggestions = false, suggestHistory = false, startupSpace = null),
            onboarded = true
        )
    }
}
