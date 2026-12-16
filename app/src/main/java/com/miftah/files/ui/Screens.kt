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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import com.miftah.files.AppViewModel
import com.miftah.files.data.DocSource
import com.miftah.files.data.FileGroup
import com.miftah.files.data.FileItem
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

@Composable
fun HomeScreen(vm: AppViewModel, hasPerm: Boolean, onGrant: () -> Unit, onPick: () -> Unit) {
    val progress by vm.progress.collectAsState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            LargeHeader(
                title = "مِفتاح",
                subtitle = if (vm.files.isEmpty()) "فاتح كل الملفات" else "${Fmt.count(vm.files.size)} ملف • ${Fmt.size(vm.totalSize)}"
            ) {
                if (hasPerm) {
                    if (vm.scanning) CircularProgressIndicator(color = Lux.Gold, strokeWidth = 2.dp, modifier = Modifier.size(22.dp).padding(end = 4.dp))
                    else GlassIconButton(Icons.Rounded.Refresh, "إعادة الفحص", { vm.scan() })
                }
            }
            if (vm.homeTab == 0) {
                SearchField(vm.query, vm::search, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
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
                            "عشان أفحص الذاكرة كلها وأصنّف ملفاتك حسب النوع والامتداد والمجلد والحجم والاسم.",
                            Icons.Rounded.Lock
                        ) { GoldButton("منح الإذن", Icons.Rounded.LockOpen, onGrant) }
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
                            FileRow(f, "${Fmt.size(f.size)} • ${f.parent.substringAfterLast('/')}") { vm.open(DocSource.of(f)) }
                        }
                    } else {
                        if (hasPerm && !vm.scanning && vm.files.isEmpty() && vm.indexLoaded) item(key = "empty") {
                            Notice("مفيش ملفات لسه", "اضغط زر التحديث فوق عشان أفحص الذاكرة.", Icons.Rounded.Search)
                        }
                        items(vm.groups, key = { it.key }, contentType = { 0 }) { g -> GroupRow(g) { vm.openGroup(g) } }
                    }
                }
            } else {
                RecentList(vm)
            }
        }
        TabBar(vm.homeTab, { if (it == 2) onPick() else vm.homeTab = it }, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun RecentList(vm: AppViewModel) {
    val list = remember(vm.recentVersion, vm.files) { vm.recentFiles() }
    LazyColumn(
        Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (list.isEmpty()) item { Notice("لسه مفتحتش ملفات", "أي ملف تفتحه هيظهر هنا بترتيب آخر فتح.", Icons.Rounded.History) }
        items(list, key = { it.path }) { f ->
            FileRow(f, infoLine(f, SortMode.OPENED, vm.recent.get(f.path))) { vm.open(DocSource.of(f)) }
        }
    }
}

@Composable
fun GroupScreen(group: FileGroup, listState: LazyListState, vm: AppViewModel, onBack: () -> Unit) {
    var extFilter by remember(group.key) { mutableStateOf<String?>(null) }
    val exts = remember(group.key) {
        if (group.mode == GroupMode.EXTENSION) emptyList()
        else group.items.groupingBy { it.ext }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }
    }
    val sorted by produceState(group.items, group.key, vm.sortMode, vm.sortDesc, extFilter, vm.recentVersion) {
        value = vm.sorted(group.items, vm.sortMode, vm.sortDesc, extFilter)
    }
    Column(Modifier.fillMaxSize()) {
        NavBar(group.title, onBack) {
            GlassIconButton(
                if (vm.sortDesc) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                "اتجاه الترتيب", { vm.toggleDesc() }
            )
        }
        Text(
            "${Fmt.count(sorted.size)} ملف • ${Fmt.size(group.totalSize)}" + (group.subtitle?.let { " • $it" } ?: ""),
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
                items(exts, key = { it.first }) { (e, n) ->
                    GlassChip((if (e.isEmpty()) "بدون" else ".${e.uppercase()}") + "  $n", extFilter == e) { extFilter = e }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        val opened = remember(vm.recentVersion) { vm.recent.copy() }
        LazyColumn(
            state = listState, modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sorted, key = { it.path }) { f ->
                FileRow(f, infoLine(f, vm.sortMode, opened[f.path] ?: 0L)) { vm.open(DocSource.of(f)) }
            }
        }
    }
}

@Composable
fun SharedScreen(sources: List<DocSource>, vm: AppViewModel, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        NavBar("${sources.size} ملفات مُشاركة", onBack)
        LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(sources, key = { it.key }) { s ->
                Row(
                    Modifier.fillMaxWidth().glass(RoundedCornerShape(18.dp)).pressable { vm.open(s) }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconTile(categoryIcon(com.miftah.files.data.FileTypes.categoryOf(s.ext)))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = Ty.row, maxLines = 1)
                        Text(Fmt.size(s.size), style = Ty.caption)
                    }
                }
            }
        }
    }
}
