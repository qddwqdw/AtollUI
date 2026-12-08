package io.github.atollui.island.model

class IslandStateManager(
    private val listener: ((primary: IslandItem?, secondary: IslandItem?, count: Int) -> Unit)? = null,
) {
    private val items = LinkedHashMap<String, IslandItem>()
    private var pinnedId: String? = null

    private var lastPrimary: IslandItem? = null
    private var lastSecondary: IslandItem? = null
    private var lastCount: Int = 0

    @Synchronized
    fun upsert(item: IslandItem, nowMs: Long = System.currentTimeMillis()) {
        val withTs = if (item.updatedAtMs == 0L) item.copy(updatedAtMs = nowMs) else item
        items[item.id] = withTs
        if (withTs.priority >= IslandItem.PRIORITY_NOTIFICATION) {
            pinnedId = item.id
        }
        notifyIfChanged()
    }

    @Synchronized
    fun remove(id: String) {
        if (items.remove(id) != null) {
            if (pinnedId == id) pinnedId = null
            notifyIfChanged()
        }
    }

    @Synchronized
    fun removeByModule(type: ModuleType) {
        val toRemove = items.values.filter { it.moduleType == type }.map { it.id }
        if (toRemove.isEmpty()) return
        toRemove.forEach {
            items.remove(it)
            if (pinnedId == it) pinnedId = null
        }
        notifyIfChanged()
    }

    @Synchronized
    fun clearAll() {
        if (items.isEmpty()) return
        items.clear()
        pinnedId = null
        notifyIfChanged()
    }

    @Synchronized
    fun cycleNext(forward: Boolean = true) {
        val sorted = sortedBaseList()
        if (sorted.size <= 1) return
        val currentIdx = sorted.indexOfFirst { it.id == (lastPrimary?.id ?: "") }.coerceAtLeast(0)
        val nextIdx = if (forward) {
            (currentIdx + 1) % sorted.size
        } else {
            (currentIdx - 1 + sorted.size) % sorted.size
        }
        pinnedId = sorted[nextIdx].id
        notifyIfChanged()
    }

    @Synchronized
    fun purgeExpired(nowMs: Long = System.currentTimeMillis()): Long {
        val expired = items.values.filter { it.expiresAtMs in 1..nowMs }.map { it.id }
        if (expired.isNotEmpty()) {
            expired.forEach {
                items.remove(it)
                if (pinnedId == it) pinnedId = null
            }
            notifyIfChanged()
        }
        return earliestExpiryLocked()
    }

    @Synchronized
    fun earliestExpiry(): Long = earliestExpiryLocked()

    @Synchronized
    fun snapshot(): List<IslandItem> = orderedListLocked()

    private fun earliestExpiryLocked(): Long {
        var minExp = Long.MAX_VALUE
        for (item in items.values) {
            if (item.expiresAtMs > 0L && item.expiresAtMs < minExp) {
                minExp = item.expiresAtMs
            }
        }
        return if (minExp == Long.MAX_VALUE) 0L else minExp
    }

    private fun sortedBaseList(): List<IslandItem> {
        return items.values.sortedWith(
            compareByDescending<IslandItem> { it.priority }
                .thenByDescending { it.updatedAtMs }
        )
    }

    private fun orderedListLocked(): List<IslandItem> {
        val base = sortedBaseList()
        val pin = pinnedId ?: return base
        val idx = base.indexOfFirst { it.id == pin }
        if (idx <= 0) return base
        val reordered = ArrayList<IslandItem>(base.size)
        reordered.add(base[idx])
        for (i in base.indices) {
            if (i != idx) reordered.add(base[i])
        }
        return reordered
    }

    private fun notifyIfChanged() {
        val ordered = orderedListLocked()
        val p = ordered.getOrNull(0)
        val s = ordered.getOrNull(1)
        val c = ordered.size
        if (p != lastPrimary || s != lastSecondary || c != lastCount) {
            lastPrimary = p
            lastSecondary = s
            lastCount = c
            listener?.invoke(p, s, c)
        }
    }
}
