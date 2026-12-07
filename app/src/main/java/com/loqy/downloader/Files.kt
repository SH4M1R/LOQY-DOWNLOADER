package com.loqy.downloader

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Abrir, compartir y borrar el archivo final de una descarga. */
object Files {
    private fun uriOf(item: DownloadItem): Uri? = item.resultUri?.let { Uri.parse(it) }

    private fun mimeOf(context: Context, item: DownloadItem, uri: Uri): String =
        context.contentResolver.getType(uri) ?: if (item.audio) "audio/*" else "video/*"

    fun open(context: Context, item: DownloadItem) {
        val uri = uriOf(item) ?: return
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeOf(context, item, uri))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Abrir con"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No hay una app para abrir este archivo", Toast.LENGTH_LONG).show()
        }
    }

    fun share(context: Context, item: DownloadItem) {
        val uri = uriOf(item) ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(context, item, uri)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Compartir"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No se pudo compartir el archivo", Toast.LENGTH_LONG).show()
        }
    }

    fun shareMany(context: Context, items: List<DownloadItem>) {
        val done = items.filter { it.resultUri != null }
        if (done.isEmpty()) {
            Toast.makeText(context, "No hay archivos terminados para compartir", Toast.LENGTH_SHORT).show()
            return
        }
        val uris = ArrayList(done.mapNotNull { uriOf(it) })
        val mime = when {
            done.all { it.audio } -> "audio/*"
            done.none { it.audio } -> "video/*"
            else -> "*/*"
        }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = mime
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(intent, "Compartir ${uris.size} archivos"))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "No se pudo compartir", Toast.LENGTH_LONG).show()
        }
    }

    /** Borra el archivo del almacenamiento. Devuelve true si desapareció. */
    fun deleteFile(context: Context, item: DownloadItem): Boolean {
        val uri = uriOf(item) ?: return true
        return try {
            context.contentResolver.delete(uri, null, null)
            true
        } catch (e: Exception) {
            false
        }
    }
}
