package com.loqy.downloader

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri

/** Solo lectura: la última descarga terminada (título, si es audio o video). Lo lee el asistente de LOQY Mobile. */
class LoqyShareProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun query(uri: Uri, projection: Array<String>?, selection: String?, selectionArgs: Array<String>?, sortOrder: String?): Cursor {
        val json = context?.getSharedPreferences("loqy_share", 0)?.getString("summary", null) ?: "{}"
        return MatrixCursor(arrayOf("json")).apply { addRow(arrayOf<Any>(json)) }
    }

    override fun getType(uri: Uri): String = "vnd.android.cursor.item/vnd.loqy.summary"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<String>?): Int = 0
}
