// SPDX-License-Identifier: MPL-2.0
// Based on CrestMobile and CrestCore, copyright 2026 Paul Davis.
package com.pauldavis.crest.model

data class Space(
    val id: String = newId(),
    val name: String = "Personal",
    val parentId: String? = null,
    val look: Look = templates.first(),
    val tabs: List<Tab> = listOf(Tab()),
    val selectedId: String? = tabs.firstOrNull()?.id,
    val folders: List<Folder> = emptyList(),
    val splitStyles: Map<String, SplitStyle> = emptyMap(),
    val archive: List<Archived> = emptyList(),
    val history: List<Visit> = emptyList(),
    val downloads: List<Download> = emptyList(),
    val cleanup: Cleanup = Cleanup.Twelve,
    val engine: Engine? = null,
    val suggestions: Boolean? = null,
    val websites: Set<String> = emptySet(),
    val permissions: Map<String, Map<Capability, SiteDecision>> = emptyMap(),
    val blockAds: Boolean? = null,
    val saveHistory: Boolean = true,
    val historyDays: Int = 0,
    val archiveDays: Int = 0,
    val downloadsDays: Int = 0,
    val privateMode: Boolean = false,
    val separatesPinnedTabs: Boolean = false,
) {
    val selected get() = tabs.firstOrNull { it.id == selectedId }
    val profileId get() = parentId ?: id
    val label get() = name.ifBlank { "Untitled Space" }
    fun tab(id: String?) = tabs.firstOrNull { it.id == id }
    fun changeTab(id: String, edit: (Tab) -> Tab) = copy(tabs = tabs.map { if (it.id == id) edit(it) else it })
    fun changeFolder(id: String, edit: (Folder) -> Folder) =
        copy(folders = folders.map { if (it.id == id) edit(it) else it })

    fun select(id: String): Space {
        if (tab(id) == null) return this
        return changeTab(id) { it.copy(lastUsed = now(), asleep = false) }.copy(selectedId = id)
    }

    fun add(tab: Tab, select: Boolean = true, first: Boolean = true): Space {
        if (this.tab(tab.id) != null) return if (select) this.select(tab.id) else this
        val next = if (first) listOf(tab) + tabs else tabs + tab
        return copy(tabs = next, selectedId = if (select || selectedId == null) tab.id else selectedId)
    }

    fun place(id: String, placement: Placement, folderId: String? = null): Space {
        val folder = folders.find { it.id == folderId }
        val section = folder?.placement ?: placement
        return changeTab(id) {
            it.copy(placement = section, folderId = folder?.id, splitId = null,
                root = if (section == Placement.Open) null else it.root ?: it.url)
        }.normalizeSplits()
    }

    fun fileTab(id: String, folder: Folder): Space {
        val source = tab(id) ?: return this
        if (folder !in folders) return this
        if (folder.placement != Placement.Open || source.splitId == null) return place(id, folder.placement, folder.id)
        return copy(tabs = tabs.map { if (it.splitId == source.splitId)
            it.copy(placement = Placement.Open, root = null, folderId = folder.id) else it })
    }

    fun reorder(id: String, target: String): Space {
        if (target == id) return this
        val destination = tab(target) ?: return this
        if (destination.splitId != null && destination.splitId == tab(id)?.splitId) {
            return moveCardTo(id, cards(id).indexOf(destination))
        }
        val placed = place(id, destination.placement, destination.folderId)
        val ordered = placed.tabs.toMutableList()
        val index = ordered.indexOfFirst { it.id == target }
        val from = ordered.indexOfFirst { it.id == id }
        if (from < 0) return this
        ordered.add(index, ordered.removeAt(from))
        return placed.copy(tabs = ordered)
    }

    fun remove(ids: Set<String>, reason: String = "Closed", archiveTabs: Boolean = true): Space {
        val keep = tabs.filterNot { it.id in ids }
        if (keep.size == tabs.size) return this
        val closed = if (archiveTabs && !privateMode) tabs.filter { it.id in ids && it.kind == Kind.Web }
            .map { Archived(it.copy(splitId = null, splitWeight = null), reason = reason) } else emptyList()
        return copy(
            tabs = keep,
            selectedId = if (selectedId in ids) keep.maxByOrNull { it.lastUsed }?.id else selectedId,
            archive = closed + archive,
        ).normalizeSplits()
    }

    fun clear(keepCurrent: Boolean, at: Long? = null): Space {
        val ids = tabs.filter { it.placement == Placement.Open && (!keepCurrent || selectedId != it.id) &&
            (at == null || (cleanup.hours > 0 && at - it.lastUsed >= cleanup.hours * 3_600_000L)) }
        return remove(ids.mapTo(mutableSetOf()) { it.id }, if (at == null) "Cleared" else "Automatic")
    }

    fun restore(id: String): Space {
        val item = archive.find { it.tab.id == id } ?: return this
        val tab = item.tab.copy(
            lastUsed = now(), asleep = false, folderId = item.tab.folderId?.takeIf { f -> folders.any { it.id == f } }
        )
        return copy(archive = archive.filterNot { it.tab.id == id }).add(tab)
    }

    fun ungroup(folderId: String): Space {
        val folder = folders.find { it.id == folderId } ?: return this
        return copy(
            folders = folders.filterNot { it.id == folderId }
                .map { if (it.parentId == folderId) it.copy(parentId = folder.parentId) else it },
            tabs = tabs.map { if (it.folderId == folderId) it.copy(folderId = folder.parentId) else it }
        )
    }

    fun cards(id: String): List<Tab> {
        val current = tab(id) ?: return emptyList()
        val group = current.splitId ?: return listOf(current)
        return tabs.filter { it.splitId == group }
    }

    fun canSplit(first: String, second: String): Boolean {
        val a = tab(first) ?: return false
        val b = tab(second) ?: return false
        if (first == second || a.kind != Kind.Web || b.kind != Kind.Web) return false
        if (a.splitId != null && a.splitId == b.splitId) return false
        return cards(first).size + cards(second).size <= 4
    }

    /** Extend an existing split without replacing its stable ID. A fifth card is never
     * silently evicted. A group of two can be joined to another group of two. */
    fun split(first: String, second: String): Space {
        if (!canSplit(first, second)) return this
        val members = cards(first) + cards(second)
        val group = members.firstNotNullOfOrNull { it.splitId } ?: newId()
        val folder = (members.firstOrNull { it.splitId != null } ?: members.first()).folderId
            ?.takeIf { id -> folders.any { it.id == id && it.placement == Placement.Open } }
        // A pin or saved tab stays put. The split gets a fresh open copy, including
        // when a link on a durable page is opened alongside that page.
        val joined = members.associate { source ->
            val member = if (source.placement == Placement.Open) source else source.copy(
                id = newId(), placement = Placement.Open, keepLoaded = false, root = null, lastUsed = now()
            )
            source.id to member.copy(splitId = group, folderId = folder, asleep = false, splitWeight = null)
        }
        val copies = joined.filter { (id, tab) -> id != tab.id }.values
        val result = tabs.map { original -> joined[original.id]?.takeIf { it.id == original.id } ?: original }
        return copy(tabs = copies + result).normalizeSplits().select(joined.getValue(first).id)
    }

    fun styleSplit(group: String, edit: (SplitStyle) -> SplitStyle): Space {
        if (tabs.none { it.splitId == group }) return this
        val next = edit(splitStyles[group] ?: SplitStyle())
        return copy(splitStyles = if (next == SplitStyle()) splitStyles - group else splitStyles + (group to next))
    }

    fun resizeSplit(id: String, weights: List<Float>): Space {
        val members = cards(id)
        if (members.size !in 2..4 || members.size != weights.size || weights.any { !it.isFinite() || it <= 0f }) return this
        val total = weights.sum()
        if (!total.isFinite()) return this
        val byTab = members.mapIndexed { index, tab -> tab.id to (weights[index] / total) }.toMap()
        return copy(tabs = tabs.map { t -> byTab[t.id]?.let { t.copy(splitWeight = it) } ?: t })
    }

    fun separate(id: String, all: Boolean): Space {
        val group = tab(id)?.splitId ?: return this
        return copy(tabs = tabs.map {
            if (it.splitId == group && (all || it.id == id)) it.copy(splitId = null, splitWeight = null) else it
        }).normalizeSplits()
    }

    fun normalizeSplits(): Space {
        val groups = tabs.filter { it.splitId != null }.groupBy { it.splitId }
        val normalized = tabs.map { t ->
            val members = groups[t.splitId]
            when {
                members == null && t.splitWeight == null -> t
                members == null || members.size !in 2..4 || members.any { it.kind != Kind.Web || it.asleep } ->
                    t.copy(splitId = null, splitWeight = null)
                else -> t
            }
        }
        val surviving = normalized.mapNotNullTo(hashSetOf()) { it.splitId }
        return copy(tabs = normalized, splitStyles = splitStyles.filterKeys { it in surviving })
    }

    /** Local tidy groups repeated hosts only. Keep split, filed, pinned and saved tabs untouched. */
    fun tidy(): Space {
        val groups = tabs.filter { it.kind == Kind.Web && it.placement == Placement.Open && it.folderId == null && it.splitId == null }
            .groupBy { Address.display(it.url) }.filterValues { it.size > 1 }
        if (groups.isEmpty()) return this
        val created = groups.mapValues { (host, _) -> Folder(name = host, placement = Placement.Open, isGroup = true) }
        val mapping = groups.flatMap { (host, tabs) -> tabs.map { it.id to created.getValue(host).id } }.toMap()
        return copy(folders = folders + created.values, tabs = tabs.map {
            mapping[it.id]?.let { folder -> it.copy(folderId = folder) } ?: it
        })
    }

    fun retain(time: Long): Space {
        fun fresh(stamp: Long, days: Int) = days == 0 || time - stamp < days * 86_400_000L
        return keepingHistory { fresh(it.time, historyDays) }.copy(
            archive = archive.filter { fresh(it.closed, archiveDays) },
            downloads = downloads.filter { fresh(it.time, downloadsDays) }
        )
    }

    fun keepingHistory(keep: (Visit) -> Boolean): Space {
        val visits = history.filter(keep)
        val hosts = visits.mapTo(hashSetOf()) { Address.host(it.url) }
        return copy(history = visits, websites = websites.intersect(hosts))
    }

    fun visited(url: String, title: String, timestamp: Long = now()): Space {
        if (!saveHistory || privateMode || !Address.isWeb(url)) return this
        val previous = history.firstOrNull { it.url == url }
        val item = Visit(url, title, timestamp, (previous?.count ?: 0) + 1)
        val visits = listOf(item) + history.filterNot { it.url == url }
        val host = Address.host(url)
        val sites = if (host.isBlank()) websites else websites + host
        if (visits.size <= 2000) return copy(history = visits, websites = sites)
        val retained = visits.take(2000)
        val evicted = Address.host(visits.last().url)
        val keepSite = evicted == host || retained.any { Address.host(it.url) == evicted }
        return copy(history = retained, websites = if (keepSite) sites else sites - evicted)
    }
}
