package com.example.shizukucopier

data class FileItem(
    val name: String,
    val path: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long
) {
    companion object {
        fun parse(parent: String, line: String): FileItem? {
            val p = line.split(SEP)
            if (p.size < 4) return null
            val path = if (parent == "/") "/" + p[0] else parent.trimEnd('/') + "/" + p[0]
            return FileItem(
                name = p[0],
                path = path,
                isDir = p[1] == "1",
                size = p[2].toLongOrNull() ?: 0L,
                modified = p[3].toLongOrNull() ?: 0L
            )
        }
    }
}
