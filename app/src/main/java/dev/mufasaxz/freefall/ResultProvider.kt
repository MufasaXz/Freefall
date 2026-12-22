package dev.mufasaxz.freefall

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileNotFoundException

/** Single, read-only content URI granted to the chosen share destination. No file on disk. */
class ResultProvider : ContentProvider() {
    override fun onCreate() = true

    private fun find(uri: Uri): RecentOutput.Result.Image? {
        val app = context?.applicationContext as? Sky ?: return null
        if (!app.unlocked) return null
        return (app.recent.get(FollowUp.Kind.IMAGE) as? RecentOutput.Result.Image)?.takeIf {
            it.uri == uri
        }
    }

    override fun getType(uri: Uri) = find(uri)?.mime

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): MatrixCursor? {
        val result = find(uri) ?: return null
        val fields = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val names = projection?.filter { it in fields }?.toTypedArray() ?: fields
        return MatrixCursor(names).apply {
            addRow(
                names.map {
                    if (it == OpenableColumns.DISPLAY_NAME) "Blu.${result.mime.substringAfter('/')}"
                    else result.bytes.size
                }
            )
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val result = find(uri)?.takeIf { mode == "r" } ?: throw FileNotFoundException()
        return openPipeHelper(uri, result.mime, null, result) { fd, _, _, _, image ->
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(fd).use { it.write(requireNotNull(image).bytes) }
            }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ) = 0

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
}
