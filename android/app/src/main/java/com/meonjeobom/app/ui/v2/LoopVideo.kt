package com.meonjeobom.app.ui.v2

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay

/**
 * 소리 없이 반복 재생하는 배경 영상. 화면을 꽉 채우고 넘치는 쪽은 가운데 기준으로 잘라 낸다 (center crop).
 * 끝과 처음이 툭 끊기지 않도록, 같은 영상을 두 개 띄워 끝나기 [fadeMs] 전에 다음 회차를 처음부터 틀고 서서히 겹쳐 넘긴다.
 */
@Composable
fun LoopVideo(
    @RawRes res: Int,
    modifier: Modifier = Modifier,
    fadeMs: Int = 800,
    play: Boolean = true,          // false면 미리 불러만 두고 기다린다. 재생 중에 false가 되면 멈춘다 (가려진 영상은 디코더를 쉬게)
    crossfade: Boolean = true,     // false면 영상 하나만 그냥 반복 (한 바퀴를 다 보여 주지 않는 짧은 화면용, 디코더 절반)
    onStarted: () -> Unit = {},    // 첫 장면이 실제로 그려지기 시작하면 한 번 부른다
) {
    val context = LocalContext.current
    val players = remember { if (crossfade) listOf(Clip(context, res), Clip(context, res)) else listOf(Clip(context, res, loopSelf = true)) }
    var front by remember { mutableIntStateOf(0) }     // 지금 보이는 쪽
    var backAlpha by remember { mutableFloatStateOf(0f) } // 뒤쪽(다음 회차) 투명도
    DisposableEffect(Unit) { onDispose { players.forEach { it.release() } } }

    val playNow by rememberUpdatedState(play)
    val started by rememberUpdatedState(onStarted)
    LaunchedEffect(Unit) {
        while (!players[0].ready || !playNow) delay(30)
        players[0].start()
        delay(150) // 첫 장면이 그려질 틈
        started()
        while (true) {
            if (!playNow) {
                players.forEach { it.pause() }
                while (!playNow) delay(60)
                players[front].start()
            }
            if (players.size < 2) { delay(60); continue }
            val a = players[front]
            val b = players[1 - front]
            val left = a.duration - a.position
            if (a.duration > 0 && left <= fadeMs && b.ready) {
                b.restart()
                // 겹쳐 넘기기
                val steps = 20
                for (i in 1..steps) {
                    backAlpha = i / steps.toFloat()
                    delay(fadeMs / steps.toLong())
                }
                a.pause()
                front = 1 - front
                backAlpha = 0f
            }
            delay(30)
        }
    }

    // 키운 영상이 틀 밖으로 삐져나와 그려지지 않게 자른다
    Box(modifier.clipToBounds()) {
        // 뷰 자리는 고정(0번 아래, 1번 위). 위쪽 투명도만 바꿔서 섞는다:
        // 0번이 보이는 중이면 1번이 서서히 나타나고, 1번이 보이는 중이면 1번이 서서히 사라져 아래 0번이 드러난다
        Surface(players[0], Modifier.fillMaxSize())
        if (players.size > 1) Surface(players[1], Modifier.fillMaxSize().alpha(if (front == 0) backAlpha else 1f - backAlpha))
    }
}

@Composable
private fun Surface(clip: Clip, modifier: Modifier) {
    AndroidView(modifier = modifier, factory = { clip.view })
}

/** 영상 하나 (MediaPlayer + TextureView) */
private class Clip(context: Context, @RawRes res: Int, loopSelf: Boolean = false) {
    val player = MediaPlayer()
    @Volatile var ready = false
    val duration get() = if (ready) player.duration else 0
    val position get() = if (ready) player.currentPosition else 0

    val view: TextureView = TextureView(context).apply {
        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                runCatching {
                    player.setDataSource(context, Uri.parse("android.resource://${context.packageName}/$res"))
                    player.setSurface(Surface(st))
                    player.setVolume(0f, 0f)
                    player.isLooping = loopSelf
                    player.setOnVideoSizeChangedListener { _, vw, vh -> crop(this@apply, vw, vh) }
                    player.setOnPreparedListener { ready = true }
                    player.prepareAsync()
                }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) =
                crop(this@apply, player.videoWidth, player.videoHeight)
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = true
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
    }

    fun start() = runCatching { player.start() }
    fun pause() = runCatching { player.pause() }
    fun restart() = runCatching { player.seekTo(0); player.start() }
    fun release() = runCatching { player.stop(); player.release() }
}

/** 영상 비율을 지키면서 뷰를 꽉 채우도록 키운다 */
private fun crop(view: TextureView, vw: Int, vh: Int) {
    val w = view.width.toFloat()
    val h = view.height.toFloat()
    if (vw <= 0 || vh <= 0 || w <= 0f || h <= 0f) return
    val scale = maxOf(w / vw, h / vh)
    view.setTransform(Matrix().apply { setScale(vw * scale / w, vh * scale / h, w / 2f, h / 2f) })
}
