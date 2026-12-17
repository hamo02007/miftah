package com.miftah.files

import android.app.Application
import android.media.MediaScannerConnection
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.miftah.files.data.Converter
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileGroup
import com.miftah.files.data.FileItem
import com.miftah.files.data.FileOps
import com.miftah.files.data.GroupMode
import com.miftah.files.data.Grouping
import com.miftah.files.data.IndexCache
import com.miftah.files.data.OpCancelled
import com.miftah.files.data.RecentStore
import com.miftah.files.data.Scanner
import com.miftah.files.data.SortMode
import com.miftah.files.data.ViewerKind
import com.miftah.files.data.baseOf
import com.miftah.files.data.openStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

sealed class Screen(val depth: Int, val id: String) {
    object Home : Screen(0, "h")
    class Group(val group: FileGroup, depth: Int) : Screen(depth, "g$depth") {
        val list = LazyListState()
    }
    class Viewer(val source: DocSource, depth: Int) : Screen(depth, "v$depth")
    class Shared(val sources: List<DocSource>, depth: Int) : Screen(depth, "s$depth")
}

/** النوافذ اللي بتطلع من تحت (على طريقة iOS) */
sealed class Overlay {
    class Menu(val targets: List<DocSource>) : Overlay()
    class Rename(val target: DocSource) : Overlay()
    class Delete(val targets: List<DocSource>) : Overlay()
    class Type(val target: DocSource) : Overlay()
    class Folder(val targets: List<DocSource>, val move: Boolean) : Overlay()
}

class OpProgress(val title: String, val name: String, val done: Int, val total: Int, val fraction: Float)

/** نتيجة أي عملية: إيه اللي اتشال وإيه اللي اتضاف — عشان نحدّث الفهرس من غير فحص كامل */
private class Change {
    val removed = HashSet<String>()
    val added = ArrayList<File>()
    val moved = HashMap<String, String>()
    val keepCreated = HashMap<String, Long>()
    var ok = 0
    var errors = 0
    var lastError: String? = null
    var cancelled = false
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

    /* التحديد المتعدد + النوافذ + العمليات */
    var selected by mutableStateOf<Set<String>>(emptySet())
        private set
    var overlay by mutableStateOf<Overlay?>(null)
    val op = MutableStateFlow<OpProgress?>(null)
    @Volatile private var cancelFlag = false
    private var busy = false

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
        val map = withContext(Dispatchers.Default) { list.associateBy { it.path } }
        val total = withContext(Dispatchers.Default) { list.sumOf { it.size } }
        files = list
        byPath = map
        totalSize = total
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
        val f = files
        val m = groupMode
        val root = Environment.getExternalStorageDirectory().absolutePath
        groupJob = viewModelScope.launch {
            groups = withContext(Dispatchers.Default) { Grouping.group(f, m, root) }
        }
    }

    fun changeMode(m: GroupMode) {
        if (m == groupMode) return
        groupMode = m
        ui.edit().putInt("group", m.ordinal).apply()
        regroup()
    }

    fun changeSort(m: SortMode) {
        if (m == sortMode) {
            sortDesc = !sortDesc
        } else {
            sortMode = m
            sortDesc = m != SortMode.NAME
        }
        ui.edit().putInt("sort", sortMode.ordinal).putBoolean("desc", sortDesc).apply()
    }

    fun toggleDesc() {
        sortDesc = !sortDesc
        ui.edit().putBoolean("desc", sortDesc).apply()
    }

    fun search(q: String) {
        query = q
        searchJob?.cancel()
        if (q.isBlank()) {
            searchResults = emptyList()
            return
        }
        val f = files
        searchJob = viewModelScope.launch {
            delay(220)
            searchResults = withContext(Dispatchers.Default) {
                val qq = Grouping.normalize(q.trim())
                val out = ArrayList<FileItem>()
                for (it in f) {
                    if (Grouping.normalize(it.name).contains(qq)) {
                        out.add(it)
                        if (out.size >= 800) break
                    }
                }
                out
            }
        }
    }

    suspend fun sorted(items: List<FileItem>, mode: SortMode, desc: Boolean, ext: String?): List<FileItem> =
        withContext(Dispatchers.Default) {
            val base = if (ext == null) items else items.filter { it.ext == ext }
            val opened: Map<String, Long> = if (mode == SortMode.OPENED) recent.copy() else emptyMap()
            Grouping.sort(base, mode, desc, opened)
        }

    fun recentFiles(): List<FileItem> = recent.ordered().mapNotNull { byPath[it] }

    /* ==================== التنقل ==================== */

    fun push(s: Screen) {
        clearSelection()
        stack.add(s)
    }

    fun pop() {
        clearSelection()
        if (stack.size > 1) stack.removeAt(stack.size - 1)
    }

    fun open(source: DocSource) {
        recent.mark(source.key)
        recentVersion++
        push(Screen.Viewer(source, stack.size))
    }

    fun openGroup(g: FileGroup) { push(Screen.Group(g, stack.size)) }

    fun openExternal(sources: List<DocSource>, asRoot: Boolean) {
        if (sources.isEmpty()) return
        sources.forEach { recent.mark(it.key) }
        recentVersion++
        clearSelection()
        val depth = if (asRoot) 0 else stack.size
        val screen: Screen = if (sources.size == 1) Screen.Viewer(sources[0], depth) else Screen.Shared(sources, depth)
        if (asRoot) {
            stack.clear()
            stack.add(screen)
        } else {
            stack.add(screen)
        }
    }

    /* ==================== التحديد ==================== */

    fun toggleSelect(path: String) {
        selected = if (path in selected) selected - path else selected + path
    }

    fun selectAll(list: List<FileItem>) {
        selected = list.mapTo(HashSet()) { it.path }
    }

    fun clearSelection() {
        if (selected.isNotEmpty()) selected = emptySet()
    }

    fun selectedSources(): List<DocSource> = selected.mapNotNull { byPath[it] }.map { DocSource.of(it) }

    /* ==================== العمليات ==================== */

    fun lastDir(): File {
        val p = ui.getString("lastDir", null)
        val f = p?.let { File(it) }
        return if (f != null && f.isDirectory) f else Environment.getExternalStorageDirectory()
    }

    private fun rememberDir(d: File) { ui.edit().putString("lastDir", d.absolutePath).apply() }

    fun cancelOp() { cancelFlag = true }

    private fun toast(msg: String) {
        Toast.makeText(getApplication(), msg, Toast.LENGTH_SHORT).show()
    }

    private fun launchOp(
        title: String,
        total: Int,
        work: (Change, (String, Int, Float) -> Unit) -> Unit,
        done: (Change) -> Unit
    ) {
        if (busy) {
            toast("استنى العملية الحالية تخلص")
            return
        }
        busy = true
        cancelFlag = false
        overlay = null
        viewModelScope.launch {
            val ch = Change()
            op.value = OpProgress(title, "", 0, total, 0f)
            withContext(Dispatchers.IO) {
                try {
                    work(ch) { name, d, f -> op.value = OpProgress(title, name, d, total, f) }
                } catch (_: OpCancelled) {
                    ch.cancelled = true
                } catch (t: Throwable) {
                    ch.errors++
                    ch.lastError = t.message
                }
            }
            op.value = null
            busy = false
            commit(ch)
            if (ch.cancelled) {
                toast("اتلغت العملية")
            } else if (ch.errors > 0) {
                toast((ch.lastError ?: "حصل خطأ") + if (ch.ok > 0) " — نجح ${ch.ok}" else "")
            } else {
                done(ch)
            }
        }
    }

    private suspend fun commit(ch: Change) {
        if (ch.removed.isEmpty() && ch.added.isEmpty()) return
        val app = getApplication<Application>()
        val current = files
        val newList = withContext(Dispatchers.IO) {
            val addItems = ch.added.mapNotNull { Scanner.itemOf(it, ch.keepCreated[it.path] ?: 0L) }
            val addedPaths = addItems.mapTo(HashSet()) { it.path }
            val base = current.filter { it.path !in ch.removed && it.path !in addedPaths }
            val l = base + addItems
            IndexCache.save(app, l)
            l
        }
        ch.moved.forEach { (a, b) -> recent.move(a, b) }
        ch.removed.filter { it !in ch.moved }.forEach { recent.remove(it) }
        applyFiles(newList)
        try {
            val paths = (ch.removed + ch.added.map { it.path }).toTypedArray()
            MediaScannerConnection.scanFile(app, paths, null, null)
        } catch (_: Throwable) {
        }
        fixStack(ch)
        selected = emptySet()
        recentVersion++
    }

    /** لو الملف المفتوح اتنقل/اتغير اسمه نحدّث العارض، ولو اتمسح نقفله */
    private fun fixStack(ch: Change) {
        for (i in stack.indices.reversed()) {
            val s = stack[i]
            if (s is Screen.Viewer) {
                val p = s.source.path ?: continue
                if (p in ch.removed) {
                    val np = ch.moved[p]
                    if (np != null) stack[i] = Screen.Viewer(DocSource.of(File(np)), s.depth) else stack.removeAt(i)
                }
            }
        }
        if (stack.isEmpty()) stack.add(Screen.Home)
    }

    private fun inputOf(s: DocSource): InputStream =
        if (s.path != null) FileInputStream(File(s.path)) else getApplication<Application>().openStream(s)

    /** نسخ (أو حفظ نسخة من ملف مُشارك) */
    fun copyTo(targets: List<DocSource>, dir: File) {
        rememberDir(dir)
        launchOp("نسخ", targets.size, { ch, rep ->
            for ((i, s) in targets.withIndex()) {
                if (cancelFlag) throw OpCancelled()
                rep(s.name, i, 0f)
                try {
                    val out = if (s.path != null) {
                        FileOps.copyFile(File(s.path), dir, { f -> rep(s.name, i, f) }, { cancelFlag })
                    } else {
                        if (!dir.isDirectory) dir.mkdirs()
                        val dst = FileOps.unique(dir, s.name)
                        inputOf(s).use { FileOps.copyData(it, dst, s.size, { f -> rep(s.name, i, f) }, { cancelFlag }) }
                        dst
                    }
                    ch.added.add(out)
                    ch.ok++
                } catch (c: OpCancelled) {
                    throw c
                } catch (t: Throwable) {
                    ch.errors++
                    ch.lastError = "${s.name}: ${t.message}"
                }
            }
        }) { ch -> toast("تم نسخ ${ch.ok} ملف إلى «${dir.name}»") }
    }

    fun moveTo(targets: List<DocSource>, dir: File) {
        rememberDir(dir)
        val local = targets.filter { it.path != null }
        launchOp("نقل", local.size, { ch, rep ->
            for ((i, s) in local.withIndex()) {
                if (cancelFlag) throw OpCancelled()
                val src = File(s.path!!)
                rep(s.name, i, 0f)
                try {
                    val out = FileOps.moveFile(src, dir, { f -> rep(s.name, i, f) }, { cancelFlag })
                    if (out.path != src.path) {
                        ch.removed.add(src.path)
                        ch.added.add(out)
                        ch.moved[src.path] = out.path
                        byPath[src.path]?.let { ch.keepCreated[out.path] = it.created }
                    }
                    ch.ok++
                } catch (c: OpCancelled) {
                    throw c
                } catch (t: Throwable) {
                    ch.errors++
                    ch.lastError = "${s.name}: ${t.message}"
                }
            }
        }) { ch -> toast("تم نقل ${ch.ok} ملف إلى «${dir.name}»") }
    }

    fun delete(targets: List<DocSource>) {
        val local = targets.filter { it.path != null }
        launchOp("حذف", local.size, { ch, rep ->
            for ((i, s) in local.withIndex()) {
                if (cancelFlag) throw OpCancelled()
                rep(s.name, i, 0f)
                val f = File(s.path!!)
                if (FileOps.delete(f)) {
                    ch.removed.add(f.path)
                    ch.ok++
                } else {
                    ch.errors++
                    ch.lastError = "تعذّر حذف ${s.name}"
                }
            }
        }) { ch -> toast("تم حذف ${ch.ok} ملف") }
    }

    fun rename(target: DocSource, newName: String) {
        val p = target.path ?: return
        launchOp("إعادة تسمية", 1, { ch, rep ->
            rep(target.name, 0, 0f)
            val src = File(p)
            val out = FileOps.rename(src, newName)
            if (out.path != src.path) {
                ch.removed.add(src.path)
                ch.added.add(out)
                ch.moved[src.path] = out.path
                byPath[src.path]?.let { ch.keepCreated[out.path] = it.created }
            }
            ch.ok++
        }) { toast("تم تغيير الاسم") }
    }

    /** تغيير الامتداد فقط (الاسم بيتغير، المحتوى زي ما هو) */
    fun changeExtension(target: DocSource, ext: String) {
        val e = ext.trim().trimStart('.').lowercase()
        val name = baseOf(target.name) + if (e.isEmpty()) "" else ".$e"
        rename(target, name)
    }

    /** تحويل حقيقي للمحتوى — والناتج بيتفتح على طول لو ملف واحد */
    fun convert(target: DocSource, kind: ViewerKind, t: Converter.Target) {
        val app = getApplication<Application>()
        launchOp("تحويل إلى ${t.label}", 1, { ch, rep ->
            rep(target.name, 0, 0f)
            val out = Converter.convert(app, target, kind, t, { f -> rep(target.name, 0, f) }, { cancelFlag })
            ch.added.addAll(out)
            ch.ok = out.size
        }) { ch ->
            val first = ch.added.firstOrNull()
            if (ch.added.size == 1 && first != null) {
                toast("تم الحفظ: ${first.name}")
                open(DocSource.of(first))
            } else {
                toast("تم إنشاء ${ch.added.size} ملف في «${first?.parentFile?.name ?: ""}»")
            }
        }
    }
}
