package com.miftah.files

import android.app.Application
import android.os.Environment
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileGroup
import com.miftah.files.data.FileItem
import com.miftah.files.data.GroupMode
import com.miftah.files.data.Grouping
import com.miftah.files.data.IndexCache
import com.miftah.files.data.RecentStore
import com.miftah.files.data.Scanner
import com.miftah.files.data.SortMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class Screen(val depth: Int) {
    object Home : Screen(0)
    class Group(val group: FileGroup, depth: Int) : Screen(depth) { val list = LazyListState() }
    class Viewer(val source: DocSource, depth: Int) : Screen(depth)
    class Shared(val sources: List<DocSource>, depth: Int) : Screen(depth)
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    val recent = RecentStore(app)
    private val ui = app.getSharedPreferences("ui", 0)

    var files by mutableStateOf<List<FileItem>>(emptyList())
        private set
    var byPath: Map<String, FileItem> = emptyMap()
        private set
    var totalSize by mutableStateOf(0L)
        private set
    var groups by mutableStateOf<List<FileGroup>>(emptyList())
        private set
    var indexLoaded by mutableStateOf(false)
        private set
    var scanning by mutableStateOf(false)
        private set
    val progress = MutableStateFlow(0)
    var autoScanned = false

    var groupMode by mutableStateOf(GroupMode.entries[ui.getInt("group", 0).coerceIn(0, GroupMode.entries.size - 1)])
        private set
    var sortMode by mutableStateOf(SortMode.entries[ui.getInt("sort", 0).coerceIn(0, SortMode.entries.size - 1)])
        private set
    var sortDesc by mutableStateOf(ui.getBoolean("desc", false))
        private set
    var query by mutableStateOf("")
        private set
    var searchResults by mutableStateOf<List<FileItem>>(emptyList())
        private set
    var homeTab by mutableIntStateOf(0)
    var recentVersion by mutableIntStateOf(0)
        private set

    val homeList = LazyListState()
    val stack = mutableStateListOf<Screen>(Screen.Home)

    private var groupJob: Job? = null
    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { IndexCache.load(app) }
            if (cached != null) applyFiles(cached)
            indexLoaded = true
        }
    }

    private suspend fun applyFiles(list: List<FileItem>) {
        val (map, total) = withContext(Dispatchers.Default) { list.associateBy { it.path } to list.sumOf { it.size } }
        files = list; byPath = map; totalSize = total
        regroup()
        if (query.isNotBlank()) search(query)
    }

    fun scan() {
        if (scanning) return
        scanning = true
        progress.value = 0
        viewModelScope.launch {
            val app = getApplication<Application>()
            val list = withContext(Dispatchers.IO) {
                val l = Scanner.scan(app, progress)
                IndexCache.save(app, l)
                l
            }
            applyFiles(list)
            scanning = false
        }
    }

    private fun regroup() {
        groupJob?.cancel()
        val f = files; val m = groupMode
        val root = Environment.getExternalStorageDirectory().absolutePath
        groupJob = viewModelScope.launch { groups = withContext(Dispatchers.Default) { Grouping.group(f, m, root) } }
    }

    fun changeMode(m: GroupMode) {
        if (m == groupMode) return
        groupMode = m; ui.edit().putInt("group", m.ordinal).apply()
        regroup()
    }

    fun changeSort(m: SortMode) {
        if (m == sortMode) { sortDesc = !sortDesc } else { sortMode = m; sortDesc = m != SortMode.NAME }
        ui.edit().putInt("sort", sortMode.ordinal).putBoolean("desc", sortDesc).apply()
    }

    fun toggleDesc() { sortDesc = !sortDesc; ui.edit().putBoolean("desc", sortDesc).apply() }

    fun search(q: String) {
        query = q
        searchJob?.cancel()
        if (q.isBlank()) { searchResults = emptyList(); return }
        val f = files
        searchJob = viewModelScope.launch {
            delay(220)
            searchResults = withContext(Dispatchers.Default) {
                val qq = Grouping.normalize(q.trim())
                val out = ArrayList<FileItem>()
                for (it in f) { if (Grouping.normalize(it.name).contains(qq)) { out.add(it); if (out.size >= 800) break } }
                out
            }
        }
    }

    suspend fun sorted(items: List<FileItem>, mode: SortMode, desc: Boolean, ext: String?): List<FileItem> =
        withContext(Dispatchers.Default) {
            val base = if (ext == null) items else items.filter { it.ext == ext }
            Grouping.sort(base, mode, desc, if (mode == SortMode.OPENED) recent.copy() else emptyMap())
        }

    fun recentFiles(): List<FileItem> = recent.ordered().mapNotNull { byPath[it] }

    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.size - 1) }

    fun open(source: DocSource) {
        recent.mark(source.key); recentVersion++
        push(Screen.Viewer(source, stack.size))
    }

    fun openGroup(g: FileGroup) = push(Screen.Group(g, stack.size))

    /** فتح جاي من تطبيق تاني (عرض/مشاركة) */
    fun openExternal(sources: List<DocSource>, asRoot: Boolean) {
        if (sources.isEmpty()) return
        sources.forEach { recent.mark(it.key) }
        recentVersion++
        val screen = if (sources.size == 1) Screen.Viewer(sources[0], if (asRoot) 0 else stack.size)
        else Screen.Shared(sources, if (asRoot) 0 else stack.size)
        if (asRoot) { stack.clear(); stack.add(screen) } else stack.add(screen)
    }
}
