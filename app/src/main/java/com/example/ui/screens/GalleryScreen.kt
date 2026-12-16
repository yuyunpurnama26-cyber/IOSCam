package com.example.ui.screens

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.rememberAsyncImagePainter
import com.example.data.MediaEntity
import com.example.model.GalleryFilter
import com.example.model.MediaType
import com.example.ui.components.LiquidGlassCircleButton
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.icons.IOSCamIcons
import com.example.ui.theme.CameraGold
import com.example.ui.theme.RecordRed
import com.example.ui.theme.StudioBlack
import com.example.ui.theme.StudioCharcoal
import com.example.ui.theme.StudioElevated
import com.example.ui.theme.TitaniumGrey
import com.example.ui.theme.TitaniumWhite
import com.example.viewmodel.GalleryViewModel
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GalleryScreen(
    viewModel: GalleryViewModel,
    onBackToCamera: () -> Unit
) {
    val items by viewModel.mediaItems.collectAsStateWithLifecycle()
    val allItems by viewModel.allItems.collectAsStateWithLifecycle()
    val selectedFilter by viewModel.selectedFilter.collectAsStateWithLifecycle()
    val selectedMediaId by viewModel.selectedMediaId.collectAsStateWithLifecycle()
    val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val selectedMedia = remember(selectedMediaId, allItems) {
        allItems.firstOrNull { it.id == selectedMediaId }
    }

    LaunchedEffect(feedback) {
        val msg = feedback ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearFeedback()
    }

    BackHandler {
        if (selectedMedia != null) {
            viewModel.closeViewer()
        } else {
            onBackToCamera()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBlack)
    ) {
        Scaffold(
            containerColor = StudioBlack,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioBlack)
                        .statusBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LiquidGlassCircleButton(
                                onClick = onBackToCamera,
                                visualSize = 40.dp,
                                modifier = Modifier.testTag("back_to_camera_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "Kembali ke Kamera",
                                    tint = TitaniumWhite,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = "Galeri",
                                style = MaterialTheme.typography.titleLarge,
                                color = TitaniumWhite
                            )
                        }

                        Text(
                            text = "${items.size} item",
                            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = TitaniumGrey
                        )
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(GalleryFilter.entries) { filter ->
                            val selected = filter == selectedFilter
                            Box(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) TitaniumWhite else StudioElevated,
                                        CircleShape
                                    )
                                    .clickable { viewModel.setFilter(filter) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) Color.Black else TitaniumWhite
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            if (items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoCamera,
                            contentDescription = null,
                            tint = TitaniumGrey,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Belum Ada Media",
                            style = MaterialTheme.typography.titleMedium,
                            color = TitaniumWhite
                        )
                        Text(
                            text = "Ambil foto, Live Foto, atau video untuk melihat hasil di sini.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TitaniumGrey
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding() + 4.dp,
                        bottom = innerPadding.calculateBottomPadding() + 16.dp,
                        start = 2.dp,
                        end = 2.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(items, key = { it.id }) { entry ->
                        GalleryGridCell(
                            entry = entry,
                            onClick = { viewModel.openViewer(entry.id) }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedMedia != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180))
        ) {
            selectedMedia?.let { media ->
                MediaViewerScreen(
                    entry = media,
                    onClose = viewModel::closeViewer,
                    onShare = {
                        viewModel.createShareIntent(media)?.let { intent ->
                            // Launched from caller via LocalContext below
                            intent
                        }
                    },
                    onExport = { viewModel.exportToDeviceGallery(media) },
                    onDelete = { viewModel.deleteItem(media) }
                )
            }
        }
    }
}

@Composable
private fun GalleryGridCell(
    entry: MediaEntity,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .background(StudioCharcoal)
            .clickable(onClick = onClick)
            .testTag("gallery_item_${entry.id}")
    ) {
        Image(
            painter = rememberAsyncImagePainter(File(entry.thumbnailPath)),
            contentDescription = entry.type.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )

        if (entry.type == MediaType.LIVE_PHOTO) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.56f), CircleShape)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    IOSCamIcons.LivePhoto(tint = TitaniumWhite, active = true, size = 11.dp)
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = TitaniumWhite
                    )
                }
            }
        }

        if (entry.type.isVideoOnly) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.62f), CircleShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = formatDuration(entry.durationMs),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = TitaniumWhite
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MediaViewerScreen(
    entry: MediaEntity,
    onClose: () -> Unit,
    onShare: () -> android.content.Intent?,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showInfoSheet by remember { mutableStateOf(false) }

    val isLivePhoto = entry.type == MediaType.LIVE_PHOTO && entry.videoPath != null
    val isVideoOnly = entry.type.isVideoOnly && entry.videoPath != null

    // Live Photo playback state: auto-plays once on open then settles into crisp still;
    // pressing & holding replays pre-capture motion -> still just like iOS Photos!
    var isPlayingLive by remember(entry.id) { mutableStateOf(isLivePhoto) }
    var isVideoPlaying by remember(entry.id) { mutableStateOf(isVideoOnly) }

    val videoPath = entry.videoPath
    val exoPlayer = remember(entry.id, videoPath) {
        if ((isLivePhoto || isVideoOnly) && videoPath != null && File(videoPath).exists()) {
            ExoPlayer.Builder(context).build().apply {
                setMediaItem(MediaItem.fromUri(Uri.fromFile(File(videoPath))))
                repeatMode = if (isVideoOnly) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                prepare()
                playWhenReady = true
            }
        } else {
            null
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (isLivePhoto && playbackState == Player.STATE_ENDED) {
                    isPlayingLive = false
                }
            }
        }
        exoPlayer?.addListener(listener)
        onDispose {
            exoPlayer?.removeListener(listener)
            exoPlayer?.release()
        }
    }

    val stillOverlayAlpha by animateFloatAsState(
        targetValue = if (isLivePhoto && isPlayingLive) 0f else 1f,
        animationSpec = tween(durationMillis = 220),
        label = "live_crossfade"
    )

    fun replayLivePhoto() {
        val player = exoPlayer ?: return
        triggerLightHaptic(context)
        isPlayingLive = true
        player.seekTo(0L)
        player.playWhenReady = true
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBlack)
    ) {
        // Main media canvas
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(entry.id, isLivePhoto, isVideoOnly) {
                    detectTapGestures(
                        onPress = {
                            if (isLivePhoto) {
                                replayLivePhoto()
                                tryAwaitRelease()
                            }
                        },
                        onTap = {
                            if (isVideoOnly && exoPlayer != null) {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                    isVideoPlaying = false
                                } else {
                                    exoPlayer.play()
                                    isVideoPlaying = true
                                }
                            } else if (isLivePhoto) {
                                replayLivePhoto()
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            if (exoPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            useController = false
                            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                            player = exoPlayer
                        }
                    },
                    update = { view -> view.player = exoPlayer },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!isVideoOnly && entry.stillPath != null) {
                Image(
                    painter = rememberAsyncImagePainter(File(entry.stillPath)),
                    contentDescription = "Pratinjau Foto",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = stillOverlayAlpha }
                )
            }

            if (isVideoOnly && !isVideoPlaying) {
                LiquidGlassCircleButton(
                    onClick = {
                        exoPlayer?.play()
                        isVideoPlaying = true
                    },
                    visualSize = 64.dp
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Putar Video",
                        tint = TitaniumWhite,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }
        }

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassCircleButton(onClick = onClose, visualSize = 42.dp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Tutup Pratinjau",
                    tint = TitaniumWhite,
                    modifier = Modifier.size(20.dp)
                )
            }

            if (isLivePhoto) {
                LiquidGlassPill(
                    onClick = { replayLivePhoto() },
                    active = isPlayingLive,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IOSCamIcons.LivePhoto(
                            tint = if (isPlayingLive) CameraGold else TitaniumWhite,
                            active = true,
                            size = 16.dp
                        )
                        Text(
                            text = if (isPlayingLive) "MEMUTAR LIVE" else "LIVE · TAHAN",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isPlayingLive) CameraGold else TitaniumWhite
                        )
                    }
                }
            } else {
                LiquidGlassSurface(
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = typeDisplayName(entry.type),
                        style = MaterialTheme.typography.labelSmall,
                        color = TitaniumWhite
                    )
                }
            }

            LiquidGlassCircleButton(
                onClick = { showInfoSheet = !showInfoSheet },
                visualSize = 42.dp,
                active = showInfoSheet
            ) {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = "Info Media",
                    tint = if (showInfoSheet) CameraGold else TitaniumWhite,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Info Overlay
        AnimatedVisibility(
            visible = showInfoSheet,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 86.dp, start = 16.dp, end = 16.dp)
        ) {
            LiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                contentPadding = PaddingValues(16.dp)
            ) {
                val dateStr = remember(entry.createdAt) {
                    SimpleDateFormat("dd MMM yyyy · HH:mm", Locale("id", "ID")).format(Date(entry.createdAt))
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(typeDisplayName(entry.type), style = MaterialTheme.typography.titleMedium, color = TitaniumWhite)
                    Text(dateStr, style = MaterialTheme.typography.bodyMedium, color = TitaniumGrey)
                    Text(
                        text = "${entry.width} × ${entry.height} · ${entry.aspectLabel} · LUT ${entry.lutName}",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = TitaniumWhite.copy(alpha = 0.85f)
                    )
                    val tags = buildList {
                        if (entry.isHdr) add("HDR Natural")
                        if (entry.isStabilized) add("Stabilizer Aktif")
                        entry.iso?.let { add("ISO $it") }
                        entry.shutterLabel?.let { add(it) }
                    }
                    if (tags.isNotEmpty()) {
                        Text(
                            text = tags.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = CameraGold
                        )
                    }
                }
            }
        }

        // Bottom Liquid Glass Action Bar
        LiquidGlassSurface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .fillMaxWidth(),
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerActionButton(
                    icon = Icons.Outlined.Share,
                    label = "Bagikan",
                    onClick = {
                        onShare()?.let { intent ->
                            context.startActivity(android.content.Intent.createChooser(intent, "Bagikan Media"))
                        }
                    }
                )
                ViewerActionButton(
                    icon = Icons.Outlined.Download,
                    label = "Simpan ke HP",
                    onClick = onExport
                )
                ViewerActionButton(
                    icon = Icons.Outlined.Delete,
                    label = "Hapus",
                    tint = RecordRed,
                    onClick = { showDeleteConfirm = true }
                )
            }
        }

        if (showDeleteConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteConfirm = false },
                containerColor = StudioElevated,
                title = { Text("Hapus Media?", color = TitaniumWhite) },
                text = { Text("Media ini akan dihapus permanen dari galeri IOSCam.", color = TitaniumGrey) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showDeleteConfirm = false
                            onDelete()
                        }
                    ) {
                        Text("Hapus", color = RecordRed)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteConfirm = false }) {
                        Text("Batal", color = TitaniumWhite)
                    }
                }
            )
        }
    }
}

@Composable
private fun ViewerActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = TitaniumWhite,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = tint)
    }
}

private fun formatDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", min, sec)
}

private fun typeDisplayName(type: MediaType): String = when (type) {
    MediaType.LIVE_PHOTO -> "Live Foto"
    MediaType.PHOTO -> "Foto"
    MediaType.PORTRAIT -> "Potret"
    MediaType.PRO_PHOTO -> "Foto Pro"
    MediaType.VIDEO -> "Video"
    MediaType.CINEMATIC -> "Sinematik"
    MediaType.SLOW_MO -> "Gerak Lambat"
    MediaType.TIME_LAPSE -> "Selang Waktu"
}

@Suppress("DEPRECATION")
private fun triggerLightHaptic(context: Context) {
    runCatching {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(18L, 100))
        } else {
            vibrator.vibrate(18L)
        }
    }
}
