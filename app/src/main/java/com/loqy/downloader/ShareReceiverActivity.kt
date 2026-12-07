package com.loqy.downloader

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity

/**
 * Receptor invisible de "Compartir → LOQY" y del widget.
 * - Modo "Preguntar": abre la app con el selector de formato.
 * - Modo "Video"/"Audio": inicia la descarga al instante con la calidad por defecto y se cierra.
 */
class ShareReceiverActivity : ComponentActivity() {

    companion object {
        const val ACTION_PASTE = "com.loqy.downloader.PASTE"
        /** Integración con LOQY Mobile: "ask", "audio" o "video". Si falta, manda la preferencia del usuario. */
        const val EXTRA_MODE = "com.loqy.EXTRA_MODE"
    }

    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action == Intent.ACTION_SEND) {
            handleText(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty(), fromClipboard = false)
        }
        // ACTION_PASTE espera a tener el foco: Android no deja leer el portapapeles antes.
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !handled && intent?.action == ACTION_PASTE) {
            val text = runCatching {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
            }.getOrNull().orEmpty()
            handleText(text, fromClipboard = true)
        }
    }

    private fun handleText(raw: String, fromClipboard: Boolean) {
        if (handled) return
        handled = true
        val url = LinkGuard.normalize(raw)?.takeIf { LinkGuard.isAllowed(it) }
        if (url == null) {
            toast(if (fromClipboard) "Copia primero el enlace de un video" else "Ese texto no contiene un enlace válido")
            openApp(null)
            return
        }
        val mode = intent?.getStringExtra(EXTRA_MODE)?.takeIf { it == "ask" || it == "audio" || it == "video" } ?: Prefs.shareMode
        if (mode == "ask" || LinkGuard.isPlaylistPage(url)) {
            openApp(url)
            return
        }
        val item = QuickDownload.build(url, audio = mode == "audio")
        DownloadData.add(item)
        if (DownloadService.enqueue(this, item.id)) {
            toast("Descarga iniciada · ${item.quality}")
        } else {
            DownloadData.update(item.id) {
                it.copy(status = DownloadStatus.ERROR, error = "Android impidió iniciar la descarga")
            }
            toast("No fue posible iniciar la descarga")
        }
        finish()
    }

    private fun openApp(url: String?) {
        startActivity(Intent(this, MainActivity::class.java).apply {
            if (url != null) {
                action = Intent.ACTION_SEND
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, url)
            }
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        })
        finish()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
