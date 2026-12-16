package com.miftah.files.data

import androidx.compose.runtime.Immutable

enum class Category(val label: String) {
    IMAGE("الصور"),
    VIDEO("الفيديو"),
    AUDIO("الصوتيات"),
    PDF("ملفات PDF"),
    DOCUMENT("المستندات"),
    SHEET("الجداول"),
    SLIDES("العروض التقديمية"),
    EBOOK("الكتب الإلكترونية"),
    TEXT("النصوص"),
    CODE("الأكواد والبرمجة"),
    WEB("صفحات الويب"),
    ARCHIVE("الملفات المضغوطة"),
    APK("التطبيقات"),
    FONT("الخطوط"),
    OTHER("أخرى")
}

enum class GroupMode(val label: String) {
    TYPE("النوع"), EXTENSION("الامتداد"), FOLDER("المجلد"), SIZE("الحجم"), NAME("الاسم")
}

enum class SortMode(val label: String) {
    NAME("الاسم"), SIZE("الحجم"), OPENED("آخر فتح"), MODIFIED("التعديل"), ADDED("الإضافة")
}

@Immutable
class FileItem(
    val path: String,
    val name: String,
    val ext: String,
    val size: Long,
    val modified: Long,
    val created: Long,
    val parent: String,
    val category: Category
)

@Immutable
class FileGroup(
    val key: String,
    val title: String,
    val subtitle: String?,
    val mode: GroupMode,
    val category: Category?,
    val items: List<FileItem>,
    val totalSize: Long
)
