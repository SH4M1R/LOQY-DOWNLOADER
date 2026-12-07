package com.loqy.downloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.loqy.downloader.ui.BrowserScreen
import com.loqy.downloader.ui.DownloadsScreen
import com.loqy.downloader.ui.FormatSheet
import com.loqy.downloader.ui.HomeScreen
import com.loqy.downloader.ui.ImportSheet
import com.loqy.downloader.ui.Loqy
import com.loqy.downloader.ui.LoqyTheme
import com.loqy.downloader.ui.SettingsScreen

/** Integración con LOQY Mobile: abre el buscador con un texto ("query"). */
private const val ACTION_SEARCH = "com.loqy.downloader.SEARCH"

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Loqy.Bg.toArgb()),
            navigationBarStyle = SystemBarStyle.dark(Loqy.NavBar.toArgb())
        )
        super.onCreate(savedInstanceState)
        // Sólo la primera vez: tras rotar/recrear no se vuelve a procesar el mismo enlace.
        if (savedInstanceState == null) handleShare(intent)
        setContent {
            LoqyTheme { LoqyApp(vm) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShare(intent)
    }

    /** Compartir > LOQY: analiza el enlace y abre directamente el selector de formato. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action == ACTION_SEARCH) {
            val q = intent.getStringExtra("query").orEmpty().trim()
            if (q.isNotEmpty()) { vm.tab = 0; vm.submitQuery(q) }
            return
        }
        if (intent?.action != Intent.ACTION_SEND || intent.type != "text/plain") return
        val raw = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        vm.tab = 0
        vm.analyze(LinkGuard.firstUrl(raw) ?: raw)
    }
}

@Composable
private fun LoqyApp(vm: MainViewModel) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val downloads by DownloadData.items.collectAsState()
    val activeCount = downloads.count { it.status.isActive }

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Opcional: sin permiso la descarga continúa igual. */ }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(Unit) {
        vm.messages.collect { snackbar.showSnackbar(it) }
    }

    Box(Modifier.fillMaxSize().background(Loqy.Bg)) {
        Scaffold(
            containerColor = Loqy.Bg,
            bottomBar = {
                NavigationBar(containerColor = Loqy.NavBar, tonalElevation = 0.dp) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Loqy.Bg, selectedTextColor = Loqy.Teal,
                        indicatorColor = Loqy.Teal, unselectedIconColor = Loqy.Muted,
                        unselectedTextColor = Loqy.Muted
                    )
                    NavigationBarItem(
                        selected = vm.tab == 0, onClick = { vm.tab = 0 }, colors = colors,
                        icon = { Icon(Icons.Rounded.Home, null) },
                        label = { Text("Inicio", fontSize = 11.sp) }
                    )
                    NavigationBarItem(
                        selected = vm.tab == 1, onClick = { vm.tab = 1 }, colors = colors,
                        icon = {
                            BadgedBox(badge = {
                                if (activeCount > 0) Badge(containerColor = Loqy.Soft) {
                                    Text("$activeCount")
                                }
                            }) { Icon(Icons.Rounded.Download, null) }
                        },
                        label = { Text("Descargas", fontSize = 11.sp) }
                    )
                    NavigationBarItem(
                        selected = vm.tab == 2, onClick = { vm.tab = 2 }, colors = colors,
                        icon = { Icon(Icons.Rounded.Settings, null) },
                        label = { Text("Ajustes", fontSize = 11.sp) }
                    )
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                AnimatedContent(
                    targetState = vm.tab,
                    transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) },
                    label = "tabs"
                ) { tab ->
                    when (tab) {
                        0 -> HomeScreen(
                            vm = vm,
                            downloads = downloads,
                            onOpenFile = { Files.open(context, it) },
                            onSeeAll = { vm.tab = 1 }
                        )
                        1 -> DownloadsScreen(
                            downloads = downloads,
                            onOpen = { Files.open(context, it) },
                            onShare = { Files.share(context, it) },
                            onShareMany = { Files.shareMany(context, it) },
                            onCancel = { vm.cancel(it) },
                            onPause = { vm.pause(it) },
                            onRetry = { vm.retry(it) },
                            onRemove = { DownloadData.remove(it.id) },
                            onDeleteFile = {
                                if (Files.deleteFile(context, it)) {
                                    DownloadData.remove(it.id)
                                    vm.toast("Archivo eliminado")
                                } else {
                                    vm.toast("No se pudo eliminar el archivo")
                                }
                            },
                            onDeleteMany = { list ->
                                var failed = 0
                                list.forEach { item ->
                                    when {
                                        item.status.isActive -> {
                                            vm.cancel(item); DownloadData.remove(item.id)
                                        }
                                        item.status == DownloadStatus.COMPLETED ->
                                            if (Files.deleteFile(context, item)) DownloadData.remove(item.id) else failed++
                                        else -> DownloadData.remove(item.id)
                                    }
                                }
                                vm.toast(
                                    if (failed == 0) "Eliminados" else "No se pudieron eliminar $failed archivo(s)"
                                )
                            },
                            onClearHistory = { DownloadData.clearFinished() },
                            onGoHome = { vm.tab = 0 }
                        )
                        else -> SettingsScreen(vm)
                    }
                }
            }
        }

        // Navegador integrado a pantalla completa (entra deslizando y con fundido)
        AnimatedContent(
            targetState = vm.browserUrl,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 10 }) togetherWith fadeOut(tween(160))
            },
            label = "browser"
        ) { url ->
            if (url != null) {
                BrowserScreen(
                    startUrl = url,
                    onClose = { vm.closeBrowser() },
                    onDownload = { vm.analyze(it) }
                )
            }
        }

        // El aviso se dibuja encima de todo (también del navegador).
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp)
        )
    }

    FormatSheet(
        state = vm.analysis,
        onDismiss = { vm.dismissAnalysis() },
        onRetry = { vm.analyze(it) },
        onVideo = { info, option, trim -> vm.downloadVideo(info, option, trim) },
        onAudio = { info, option, trim -> vm.downloadAudio(info, option, trim) },
        onOpenPlaylist = { vm.analyzePlaylist(it) },
        onDownloadPlaylist = { info, entries, audio, video, audioOpt, numbered ->
            vm.downloadPlaylist(info, entries, audio, video, audioOpt, numbered)
        }
    )

    ImportSheet(
        state = vm.importState,
        onDismiss = { vm.dismissImport() },
        onChoose = { vm.chooseImportList(it) },
        onToggle = { vm.toggleImportTrack(it) },
        onAll = { vm.setImportAll(it) },
        onDownload = { option, numbered -> vm.downloadImport(option, numbered) }
    )
}
