package com.risediary.app.data.library

import javax.inject.Inject
import javax.inject.Singleton

/** Owners may be players, timers or unsaved forms. Reservation closes the check/delete race. */
@Singleton
class LibraryUsageRegistry @Inject constructor() {
    private val guard = Any()
    private val owners = HashMap<Any, String>()
    private val deleting = HashSet<String>()
    private var relocating = false
    fun hold(owner: Any, id: String): Boolean = synchronized(guard) {
        if (relocating || id in deleting) false else { owners[owner] = id; true }
    }
    fun release(owner: Any) { synchronized(guard) { owners.remove(owner) } }
    fun reserveRelocation(): AutoCloseable = synchronized(guard) {
        check(!relocating && owners.isEmpty() && deleting.isEmpty()) { "请先关闭正在观看的视频、封面或未保存的记录" }
        relocating = true
        AutoCloseable { synchronized(guard) { relocating = false } }
    }

    fun reserveDeletion(ids: Set<String>): AutoCloseable = synchronized(guard) {
        check(!relocating && owners.values.none { it in ids } && deleting.none { it in ids }) { "有素材正在使用，请先关闭观看、计时或未保存的记录" }
        deleting.addAll(ids)
        AutoCloseable { synchronized(guard) { deleting.removeAll(ids) } }
    }
}
