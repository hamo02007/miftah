package com.miftah.files.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.miftah.files.Actions
import com.miftah.files.AppViewModel
import com.miftah.files.Overlay
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileGroup
import com.miftah.files.data.FileItem
import com.miftah.files.data.FileTypes
import com.miftah.files.data.Fmt
import com.miftah.files.data.GroupMode
import com.miftah.files.data.SortMode

private fun infoLine(f: FileItem, mode: SortMode, opened: Long): String {
    val d = when (mode) {
        SortMode.OPENED -> if (opened > 0) "فُتح ${Fmt.date(opened)}" else "لم يُفتح بعد"
        SortMode.ADDED -> "أُضيف ${Fmt.date(f.created)}"
        else -> Fmt.date(f.modified)
    }
    return "${Fmt.size(f.size)} • $d"
}

/** صف ملف بيدعم: ضغطة = فتح، ضغطة مطولة = تحديد، وأثناء التحديد الضغطة بتحدد/تلغي */
@Composable
private fun SelectableRow(vm: AppViewModel, f: FileItem, info: String) {
    val selecting = vm.selected.isNotEmpty()
    FileRow(
        f, info,
        selected = f.path in vm.selected,
        selecting = selecting,
        onLongClick = { vm.toggleSelect(f.path) }
    ) {
        if (selecting) vm.toggleSelect(f.path) else vm.open(DocSource.of(f))
    }
}

/** شريط الأوامر السفلي للتحديد المتعدد */
@Composable
fun SelectionActions(vm: AppViewModel, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val count = vm.selected.size
    val targets: () -> List<DocSource> = { vm.selectedSources() }
    Row(
        modifier.navigationBarsPadding().padding(horizontal = 10.dp).padding(bottom = 12.dp)
            .glass(RoundedCornerShape(26.dp), strong = true).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        ActionIcon(Icons.Rounded.ContentCopy, "نسخ", true) { vm.overlay = Overlay.Folder(targets(), move = false) }
        ActionIcon(Icons.Rounded.ContentCut, "نقل", true) { vm.overlay = Overlay.Folder(targets(), move = true) }
        ActionIcon(Icons.Rounded.Share, "مشاركة", true) { Actions.shareMany(ctx, targets()) }
        ActionIcon(Icons.Rounded.Edit, "تسمية", count == 1) { targets().firstOrNull()?.let { vm.overlay = Overlay.Rename(it) } }
        ActionIcon(Icons.Rounded.SwapHoriz, "النوع", count == 1) { targets().firstOrNull()?.let { vm.overlay = Overlay.Type(it) } }
        ActionIcon(Icons.Rounded.Delete, "حذف", true, danger = true) { vm.overlay = Overlay.Delete(targets()) }
    }
}

@Composable
private fun ActionIcon(icon: ImageVector, label: String, enabled: Boolean, danger: Boolean = false, onClick: () -> Unit) {
    val tint = if (danger) Lux.Danger else Lux.Gold
    Column(
        Modifier.width(56.dp).alpha(if (enabled) 1f else 0.3f)
            .then(if (enabled) Modifier.pressable(onClick) else Modifier)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = Ty.caption.copy(fontSize = 11.sp, color = if (danger) Lux.Danger else Lux.Cream), maxLines = 1)
    }
}

@Composable
fun HomeScreen(vm: AppViewModel, hasPerm: Boolean, onGrant: () -> Unit, onPick: () -> Unit) {
    val progress by vm.progress.collectAsState()
    val selecting = vm.selected.isNotEmpty()
    val recentList = remember(vm.recentVersion, vm.files) { vm.recentFiles() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting) {
                SelectionBar(vm.selected.size, { vm.clearSelection() }) {
                    vm.selectAll(if (vm.homeTab == 1) recentList else vm.searchResults)
                }
            } else {
                Column(Modifier.statusBarsPadding()) {
                    LargeHeader(
                        title = "مِفتاح",
                        subtitle = if (vm.files.isEmpty()) "فاتح كل الملفات" else "${Fmt.count(vm.files.size)} ملف • ${Fmt.size(vm.totalSize)}"
                    ) {
                        if (hasPerm) {
                            if (vm.scanning) {
                                CircularProgressIndicator(color = Lux.Gold, strokeWidth = 2.dp, modifier = Modifier.padding(end = 8.dp).size(22.dp))
                            } else {
                                GlassIconButton(Icons.Rounded.Refresh, "إعادة الفحص", { vm.scan() })
                            }
                        }
                    }
                }
            }
            if (vm.homeTab == 0) {
                SearchField(vm.query, { vm.search(it) }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                if (vm.query.isBlank()) {
                    Segmented(
                        GroupMode.entries.map { it.label }, vm.groupMode.ordinal,
                        { vm.changeMode(GroupMode.entries[it]) }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                LazyColumn(
                    state = vm.homeList, modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!hasPerm) item(key = "perm") {
                        Notice(
                            "محتاج إذن الوصول لكل الملفات",
                            "عشان أفحص الذاكرة كلها وأصنّف ملفاتك، وأقدر أنسخ وأنقل وأمسح وأغيّر الأسماء.",
                            Icons.Rounded.Lock
                        ) { GoldButton("منح الإذن", Icons.Rounded.LockOpen, onClick = onGrant) }
                    }
                    if (vm.scanning) item(key = "scan") {
                        Row(Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = Lux.Gold, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(12.dp))
                            Text("جارٍ فحص الذاكرة… ${Fmt.count(progress)} ملف", style = Ty.row)
                        }
                    }
                    if (vm.query.isNotBlank()) {
                        item(key = "sh") { Text("${Fmt.count(vm.searchResults.size)} نتيجة", style = Ty.gold, modifier = Modifier.padding(4.dp)) }
                        items(vm.searchResults, key = { "s" + it.path }, contentType = { 1 }) { f ->
                            SelectableRow(vm, f, "${Fmt.size(f.size)} • ${f.parent.substringAfterLast('/')}")
                        }
                    } else {
                        if (hasPerm && !vm.scanning && vm.files.isEmpty() && vm.indexLoaded) item(key = "empty") {
                            Notice("مفيش ملفات لسه", "اضغط زر التحديث فوق عشان أفحص الذاكرة.", Icons.Rounded.Search)
                        }
                        items(vm.groups, key = { it.key }, contentType = { 0 }) { g -> GroupRow(g) { vm.openGroup(g) } }
                    }
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (recentList.isEmpty()) item { Notice("لسه مفتحتش ملفات", "أي ملف تفتحه هيظهر هنا بترتيب آخر فتح.", Icons.Rounded.History) }
                    items(recentList, key = { it.path }) { f ->
                        SelectableRow(vm, f, infoLine(f, SortMode.OPENED, vm.recent.get(f.path)))
                    }
                }
            }
        }
        if (selecting) {
            SelectionActions(vm, Modifier.align(Alignment.BottomCenter))
        } else {
            TabBar(vm.homeTab, { tab ->
                if (tab == 2) {
                    onPick()
                } else {
                    vm.homeTab = tab
                }
                Unit
            }, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
fun GroupScreen(group: FileGroup, listState: LazyListState, vm: AppViewModel, onBack: () -> Unit) {
    // المجموعة بتتحدث تلقائيًا بعد أي نسخ/نقل/حذف
    val live: FileGroup = vm.groups.firstOrNull { it.key == group.key } ?: group
    val items: List<FileItem> = if (vm.groups.isNotEmpty() && vm.groups.none { it.key == group.key }) emptyList() else live.items
    var extFilter by remember(group.key) { mutableStateOf<String?>(null) }
    val exts: List<Pair<String, Int>> = remember(items) {
        if (group.mode == GroupMode.EXTENSION) emptyList()
        else items.groupingBy { it.ext }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
    }
    val sorted by produceState(items, items, vm.sortMode, vm.sortDesc, extFilter, vm.recentVersion) {
        value = vm.sorted(items, vm.sortMode, vm.sortDesc, extFilter)
    }
    val opened = remember(vm.recentVersion) { vm.recent.copy() }
    val selecting = vm.selected.isNotEmpty()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting) {
                SelectionBar(vm.selected.size, { vm.clearSelection() }) { vm.selectAll(sorted) }
            } else {
                NavBar(live.title, onBack) {
                    GlassIconButton(
                        if (vm.sortDesc) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                        "اتجاه الترتيب", { vm.toggleDesc() }
                    )
                }
            }
            Text(
                "${Fmt.count(sorted.size)} ملف • ${Fmt.size(live.totalSize)}" + (if (live.subtitle != null) " • " + live.subtitle else ""),
                style = Ty.caption, modifier = Modifier.padding(horizontal = 20.dp), maxLines = 1
            )
            Spacer(Modifier.height(6.dp))
            Text("ترتيب حسب", style = Ty.gold, modifier = Modifier.padding(horizontal = 20.dp))
            Segmented(
                SortMode.entries.map { it.label }, vm.sortMode.ordinal, { vm.changeSort(SortMode.entries[it]) },
                Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            if (exts.size > 1) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { GlassChip("الكل", extFilter == null) { extFilter = null } }
                    items(exts, key = { it.first }) { p ->
                        val label = (if (p.first.isEmpty()) "بدون" else "." + p.first.uppercase()) + "  " + p.second
                        GlassChip(label, extFilter == p.first) { extFilter = p.first }
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
            LazyColumn(
                state = listState, modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (sorted.isEmpty()) item { Notice("المجموعة فاضية", "كل الملفات اللي كانت هنا اتنقلت أو اتمسحت.") }
                items(sorted, key = { it.path }) { f ->
                    SelectableRow(vm, f, infoLine(f, vm.sortMode, opened[f.path] ?: 0L))
                }
            }
        }
        if (selecting) SelectionActions(vm, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
fun SharedScreen(sources: List<DocSource>, vm: AppViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        NavBar("${sources.size} ملفات مُشاركة", onBack) {
            GlassIconButton(Icons.Rounded.ContentCopy, "حفظ الكل", { vm.overlay = Overlay.Folder(sources, move = false) })
        }
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sources, key = { it.key }) { s ->
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp))
                        .pressableLong({ vm.open(s) }, { vm.overlay = Overlay.Menu(listOf(s)) }).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTile(categoryIcon(FileTypes.categoryOf(s.ext)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = Ty.row, maxLines = 1)
                        Text(Fmt.size(s.size), style = Ty.caption.copy(color = Color(0xA6F5F5F0)))
                    }
                }
            }
        }
    }
}
