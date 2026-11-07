package com.biosensor.migratedev.port.adapter.localport.file

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import com.biosensor.migratedev.port.adapter.localport.FileDeleteResult
import com.biosensor.migratedev.port.adapter.localport.FileEntry
import com.biosensor.migratedev.port.adapter.localport.FileSpace
import com.biosensor.migratedev.port.adapter.localport.FileStore
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import okio.HashingSource
import okio.blackholeSink
import okio.Sink
import okio.Source
import okio.buffer
import okio.sink
import okio.source

internal class CgmDocumentStore(
    context: Context,
    private val privateFiles: FileStore,
) : FileStore by privateFiles {
    private val app = context.applicationContext
    private val resolver = app.contentResolver
    private val settings = app.getSharedPreferences("cgm_documents", Context.MODE_PRIVATE)

    fun hasAccess(): Boolean = treeUri() != null

    @Synchronized
    fun select(uri: Uri) {
        require(uri.authority == DOCUMENTS_AUTHORITY &&
            DocumentsContract.getTreeDocumentId(uri) in setOf("primary:Documents", "home:")) {
            "请选择手机内部存储的 Documents 目录"
        }
        resolver.takePersistableUriPermission(
            uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        check(settings.edit().putString("tree", uri.toString()).commit()) {
            "无法保存 Documents 目录授权"
        }
    }

    @Synchronized
    fun preserveLegacyFiles() {
        val tree = treeUri() ?: throw IOException("请先授权 Documents 目录")
        if (settings.getString("archivedTree", null) == tree.toString()) return
        val roots = listOfNotNull(
            "internal" to File(app.filesDir, "received"),
            app.getExternalFilesDir(null)?.let { "external" to File(it, "received") }
        )
        for ((location, root) in roots) {
            if (!root.exists()) continue
            archiveDirectory(root, root, location)
        }
        check(settings.edit().putString("archivedTree", tree.toString()).commit()) {
            "无法记录旧缓存归档状态"
        }
    }

    private fun archiveDirectory(root: File, directory: File, location: String) {
        val children = directory.listFiles() ?: throw IOException("无法读取旧缓存目录")
        for (child in children) {
            if (child.isDirectory) {
                archiveDirectory(root, child, location)
                continue
            }
            val digest = sha256(child.source())
            val path = "preserved/legacy/$location/$digest/${child.relativeTo(root).invariantSeparatorsPath}"
            val existingDigest = try {
                sha256(read(FileSpace.RECEIVED, path))
            } catch (_: FileNotFoundException) {
                null
            }
            if (existingDigest != digest) {
                write(FileSpace.RECEIVED, path).buffer().use { target ->
                    child.source().use { target.writeAll(it) }
                }
                check(sha256(read(FileSpace.RECEIVED, path)) == digest) { "旧缓存归档校验失败" }
            }
        }
    }

    override fun read(space: FileSpace, relativePath: String): Source {
        if (space != FileSpace.RECEIVED) return privateFiles.read(space, relativePath)
        val uri = resolve(relativePath) ?: throw FileNotFoundException(relativePath)
        return resolver.openInputStream(uri)?.source() ?: throw IOException("无法打开测量文件")
    }

    override fun write(space: FileSpace, relativePath: String, append: Boolean): Sink {
        if (space != FileSpace.RECEIVED) return privateFiles.write(space, relativePath, append)
        val uri = resolve(relativePath, create = true) ?: throw IOException("无法创建测量文件")
        return resolver.openOutputStream(uri, if (append) "wa" else "rwt")?.sink()
            ?: throw IOException("无法写入测量文件")
    }

    override fun list(space: FileSpace, relativePath: String): List<FileEntry> {
        if (space != FileSpace.RECEIVED) return privateFiles.list(space, relativePath)
        val root = resolve(relativePath) ?: return emptyList()
        return listFiles(root, relativePath)
    }

    override fun delete(space: FileSpace, relativePath: String): FileDeleteResult {
        if (space != FileSpace.RECEIVED) return privateFiles.delete(space, relativePath)
        val uri = resolve(relativePath) ?: return FileDeleteResult.None
        return if (DocumentsContract.deleteDocument(resolver, uri)) FileDeleteResult.Done
        else FileDeleteResult.Failed("无法删除测量文件")
    }

    private fun treeUri(): Uri? {
        val uri = settings.getString("tree", null)?.let(Uri::parse) ?: return null
        return uri.takeIf {
            resolver.persistedUriPermissions.any { grant ->
                grant.uri == uri && grant.isReadPermission && grant.isWritePermission
            }
        }
    }

    private fun resolve(path: String, create: Boolean = false): Uri? {
        val tree = treeUri() ?: throw IOException("请先授权 Documents 目录")
        var parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        if (path.isEmpty()) return parent
        val segments = path.split('/')
        require(segments.all { it.isNotBlank() && it != "." && it != ".." && '\\' !in it }) {
            "测量文件路径无效"
        }
        for ((index, name) in segments.withIndex()) {
            val directory = !create || index != segments.lastIndex
            val match = children(parent).singleOrNull { it.name == name }
            if (match != null) {
                if (index != segments.lastIndex || create) {
                    check(match.isDirectory == directory) { "测量文件与目录名称冲突" }
                }
                parent = match.uri
            } else {
                if (!create) return null
                val mime = if (directory) Document.MIME_TYPE_DIR else "text/plain"
                parent = DocumentsContract.createDocument(resolver, parent, mime, name)
                    ?: throw IOException("无法创建测量文件或目录")
            }
        }
        return parent
    }

    private fun listFiles(parent: Uri, path: String): List<FileEntry> = children(parent).flatMap { child ->
        val childPath = if (path.isEmpty()) child.name else "$path/${child.name}"
        if (child.isDirectory) listFiles(child.uri, childPath)
        else listOf(FileEntry(childPath, child.size, child.modified))
    }

    private fun children(parent: Uri): List<Child> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
        val projection = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED,
        )
        return resolver.query(uri, projection, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    add(Child(
                        DocumentsContract.buildDocumentUriUsingTree(parent, cursor.getString(0)),
                        cursor.getString(1),
                        cursor.getString(2) == Document.MIME_TYPE_DIR,
                        if (cursor.isNull(3)) null else cursor.getLong(3),
                        if (cursor.isNull(4)) null else cursor.getLong(4),
                    ))
                }
            }
        } ?: throw IOException("无法列出 Documents 目录")
    }

    private data class Child(
        val uri: Uri, val name: String, val isDirectory: Boolean, val size: Long?, val modified: Long?,
    )

    private fun sha256(source: Source): String = HashingSource.sha256(source).use { hashing ->
        hashing.buffer().use { it.readAll(blackholeSink()) }
        hashing.hash.hex()
    }

    companion object {
        private const val DOCUMENTS_AUTHORITY = "com.android.externalstorage.documents"

        fun initialUri(): Uri = DocumentsContract.buildDocumentUri(DOCUMENTS_AUTHORITY, "primary:Documents")
    }
}
