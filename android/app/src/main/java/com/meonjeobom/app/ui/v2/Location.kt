package com.meonjeobom.app.ui.v2

import androidx.compose.ui.draw.scale
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.LocMap
import com.meonjeobom.app.data.LocShare
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.body
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.time.Duration
import java.time.LocalDateTime
import kotlin.math.roundToInt

// ───────────────────────── 부모님 앱: 위치 공유 동의 ─────────────────────────

private fun hasLocationPermission(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/**
 * 위치 공유 켜기·끄기 + 보여 줄 자녀 고르기. 누르는 즉시 서버에 저장한다.
 * 켤 때 휴대폰 위치 권한을 묻는다 (앱을 켜 둔 동안만 쓴다).
 */
@Composable
fun LocationShareCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var share by remember { mutableStateOf<LocShare?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var granted by remember { mutableStateOf(hasLocationPermission(context)) }
    LaunchedEffect(Unit) { runCatching { IncidentStore.api.locationShare(Session.seniorId) }.onSuccess { share = it } }

    fun save(on: Boolean, viewers: List<Long>? = null) {
        scope.launch {
            runCatching { IncidentStore.api.saveLocationShare(Session.seniorId, body("on" to on, "viewers" to viewers)) }
                .onSuccess { share = it; note = null }
                .onFailure { note = "바꾸지 못했어요. 다시 눌러 주세요" }
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        granted = r.values.any { it }
        save(true)
    }

    val s = share
    Card(onClick = {
        if (s == null) return@Card
        if (s.on) save(false) else if (granted) save(true)
        else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                H("내 위치", 19)
                P("길을 잃거나 늦게까지 안 들어오시면 가족이 찾을 수 있어요", 16)
            }
            val toggle = {
                if (s != null) {
                    if (s.on) save(false) else if (granted) save(true)
                    else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            }
            when (s?.on) {
                null -> Chip("확인 중", size = 17)
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (s.on) "켜짐" else "꺼짐", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (s.on) C.GreenInk else C.Gray)
                    androidx.compose.material3.Switch(checked = s.on, onCheckedChange = { toggle() },
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp).scale(1.2f),
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = C.Green))
                }
            }
        }
    }
    if (s?.on == true) {
        Card(color = C.BlueBg) {
            H("누구에게 보여 줄까요?", 18)
            P("고른 자녀만 지도에서 위치를 봐요. 누르면 바뀌어요.", 15, C.Sub)
            s.family.forEach { m ->
                val label = m.name + (m.relation?.let { " ($it)" } ?: "")
                Btn(
                    (if (m.canSee) "✓  " else "") + label,
                    {
                        val next = s.family.filter { if (it.id == m.id) !it.canSee else it.canSee }.map { it.id }
                        save(true, next)
                    },
                    bg = if (m.canSee) C.Bg else C.ChipBg, fg = if (m.canSee) C.Blue else C.Sub,
                    border = if (m.canSee) C.Blue else C.Line, height = 56.dp, fontSize = 18,
                )
            }
            if (s.family.none { it.canSee }) P("아무에게도 보이지 않아요", 15, C.RedInk)
            if (!granted) {
                P("휴대폰에서 위치 사용을 허락해야 가족이 볼 수 있어요", 16, C.Sub)
                Btn("위치 사용 허락하기", { ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) },
                    bg = C.Bg, fg = C.Blue, border = C.Blue, height = 56.dp, fontSize = 18)
            }
        }
    }
    if (note != null) P(note!!, 15, C.RedInk)
}

/**
 * 부모님 앱이 켜져 있는 동안 위치를 보낸다. 위치 공유가 켜져 있고 권한이 있을 때만.
 * 1분에 한 번까지만 보낸다. 백그라운드 위치는 쓰지 않는다.
 */
@SuppressLint("MissingPermission")
@Composable
fun LocationReporter() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(false) }
    // 가장 최근 위치만 들고 있다가 1분마다 보낸다 (그사이 들어온 위치를 버리지 않게)
    var latest by remember { mutableStateOf<Location?>(null) }
    DisposableEffect(on) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = LocationListener { latest = it }
        if (on && hasLocationPermission(context)) {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter {
                runCatching { lm.isProviderEnabled(it) }.getOrDefault(false)
            }
            providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }?.let { latest = it }
            providers.forEach { runCatching { lm.requestLocationUpdates(it, 30_000L, 10f, listener, Looper.getMainLooper()) } }
        }
        onDispose { runCatching { lm.removeUpdates(listener) } }
    }
    LaunchedEffect(Unit) {
        var sent: Location? = null
        var sentAt = 0L
        while (true) {
            runCatching { IncidentStore.api.locationShare(Session.seniorId) }.onSuccess { on = it.on }
            val loc = latest
            val now = System.currentTimeMillis()
            // 새 위치이거나, 같은 자리라도 5분이 지났으면 보낸다 (그대로 계신다는 것도 알 수 있게)
            if (on && loc != null && (loc !== sent || now - sentAt > 5 * 60_000)) {
                runCatching {
                    IncidentStore.api.sendLocation(Session.seniorId,
                        body("lat" to loc.latitude, "lng" to loc.longitude, "accuracy" to loc.accuracy.toDouble()))
                }.onSuccess { sent = loc; sentAt = now }
            }
            delay(if (sent == null) 5_000 else 60_000)
        }
    }
}

// ───────────────────────── 자녀 앱: 부모님 위치 ─────────────────────────

/** 서버 위치를 주기적으로 읽는다 (보이지 않으면 message 에 이유) */
@Composable
fun rememberParentLocation(everyMs: Long = 10_000): LocMap? {
    var map by remember { mutableStateOf<LocMap?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            runCatching { IncidentStore.api.parentLocation(Session.seniorId, Session.guardianId.value) }.onSuccess { map = it }
            delay(everyMs)
        }
    }
    return map
}

private fun ago(at: String?): String {
    val t = runCatching { LocalDateTime.parse(at) }.getOrNull() ?: return ""
    val m = Duration.between(t, LocalDateTime.now()).toMinutes()
    return when {
        m < 1 -> "방금"
        m < 60 -> "${m}분 전"
        m < 60 * 24 -> "${m / 60}시간 전"
        else -> "${m / 60 / 24}일 전"
    }
}

private fun meters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Int {
    val r = FloatArray(1)
    Location.distanceBetween(lat1, lng1, lat2, lng2, r)
    return r[0].roundToInt()
}

/** "집에서 약 350m" · "집 근처" */
fun homeDistance(m: LocMap): String? {
    val last = m.last ?: return null
    val hl = m.homeLat ?: return null
    val hg = m.homeLng ?: return null
    val d = meters(hl, hg, last.lat, last.lng)
    return when {
        d < 100 -> "집 근처"
        d < 1000 -> "집에서 약 ${(d / 10) * 10}m"
        else -> "집에서 약 ${"%.1f".format(d / 1000.0)}km"
    }
}

/** 자녀 홈 카드: 마지막 위치 한 줄 + 눌러서 지도 */
@Composable
fun ParentLocationCard(onOpen: () -> Unit) {
    val m = rememberParentLocation(30_000)
    Card(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                H("어머니 위치", 17)
                val line = when {
                    m == null -> "확인 중"
                    !m.visible -> m.message ?: "볼 수 없어요"
                    m.last == null -> m.message ?: "아직 받은 위치가 없어요"
                    else -> listOfNotNull(ago(m.last.at), homeDistance(m)).joinToString(" · ")
                }
                P(line, 14)
            }
            Text("지도 ›", fontSize = 14.sp, color = C.Blue, fontWeight = FontWeight.Bold)
        }
    }
}

/** 자녀 앱: 부모님 위치 지도 (최근 24시간 동선) */
@Composable
fun ParentMapScreen(onBack: () -> Unit) {
    val m = rememberParentLocation()
    Page(title = "어머니 위치", onBack = onBack) {
        when {
            m == null -> P("불러오는 중…", 15)
            !m.visible -> Card(color = C.ChipBg) {
                H(m.message ?: "볼 수 없어요", 17)
                P("위치 공유는 어머니 폰에서만 켜고, 보여 줄 자녀도 어머니가 골라요.", 15, C.Sub)
            }
            else -> {
                Box(Modifier.fillMaxWidth().height(380.dp).clip(RoundedCornerShape(20.dp))) { OsmMap(m) }
                Text("© OpenStreetMap contributors", fontSize = 11.sp, color = C.Dim)
                Card {
                    if (m.last == null) H(m.message ?: "아직 받은 위치가 없어요", 17)
                    else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            H("마지막 위치 · ${ago(m.last.at)}", 18)
                            if (m.last.source == "예시") { Box(Modifier.padding(start = 8.dp)) { Chip("예시 동선") } }
                        }
                        homeDistance(m)?.let { P(it, 15, C.Sub) }
                        P("최근 24시간 동안 ${m.trail.size}번 받았어요" + (m.last.accuracy?.let { " · 오차 약 ${it.roundToInt()}m" } ?: ""), 14)
                    }
                }
                m.usual?.let { u ->
                    Card {
                        H("평소 범위 · 집에서 ${u.km}km", 16)
                        P(u.basis, 13, C.Sub)
                        P("밤에 이 범위를 벗어나시거나 낮에 범위 밖에서 계속 멀어지시면 예방 에이전트가 알려요. 기록으로 계산한 규칙이고 예측은 아니에요.", 13)
                    }
                }
                Card(color = C.BlueBg) {
                    H("같이 보는 가족", 16)
                    P(m.viewerNames.joinToString(" · ").ifEmpty { "없음" }, 15, C.Sub)
                    P("어머니가 고른 자녀에게만 똑같이 보여요", 13)
                }
            }
        }
    }
}

private fun dot(fill: Int, size: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(fill)
    setStroke(size / 6, android.graphics.Color.WHITE)
    setSize(size, size)
}


/** osmdroid 지도: 집(회색 점) · 동선(파란 선) · 마지막 위치(파란 점) */
@Composable
private fun OsmMap(m: LocMap) {
    val context = LocalContext.current
    val view = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = context.cacheDir.resolve("osmdroid")
            osmdroidTileCache = context.cacheDir.resolve("osmdroid/tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK) // OpenStreetMap 기본 지도 (키 필요 없음, 시연 정도의 적은 사용량)
            setMultiTouchControls(true)
            zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
            controller.setZoom(16.0)
        }
    }
    var fitted by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        view.onResume()
        onDispose { view.onPause(); view.onDetach() }
    }
    AndroidView({ view }, Modifier.fillMaxWidth().height(380.dp)) { v ->
        v.overlays.clear()
        val pts = m.trail.map { GeoPoint(it.lat, it.lng) }
        if (pts.size >= 2) v.overlays.add(Polyline(v).apply {
            setPoints(pts)
            outlinePaint.color = 0xFF3182F6.toInt()
            outlinePaint.strokeWidth = 10f
            outlinePaint.alpha = 170
        })
        val density = context.resources.displayMetrics.density
        // 평소 범위 (점선 대신 옅은 원)
        val u = m.usual
        if (u != null && m.homeLat != null && m.homeLng != null) v.overlays.add(org.osmdroid.views.overlay.Polygon(v).apply {
            points = org.osmdroid.views.overlay.Polygon.pointsAsCircle(GeoPoint(m.homeLat, m.homeLng), u.km * 1000)
            fillPaint.color = 0x223182F6
            outlinePaint.color = 0x883182F6.toInt()
            outlinePaint.strokeWidth = 4f
            title = "평소 범위 ${u.km}km"
        })
        if (m.homeLat != null && m.homeLng != null) v.overlays.add(Marker(v).apply {
            position = GeoPoint(m.homeLat, m.homeLng)
            icon = dot(0xFF8B95A1.toInt(), (18 * density).toInt())
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            title = "집"
        })
        m.last?.let { last ->
            v.overlays.add(Marker(v).apply {
                position = GeoPoint(last.lat, last.lng)
                icon = dot(0xFF3182F6.toInt(), (26 * density).toInt())
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                title = "마지막 위치 · ${ago(last.at)}"
            })
        }
        // 처음 한 번만 동선·집이 다 보이게 맞춘다 (그 뒤엔 자녀가 움직인 화면을 그대로 둔다)
        if (!fitted) {
            val all = pts + listOfNotNull(m.homeLat?.let { la -> m.homeLng?.let { GeoPoint(la, it) } })
            if (all.size >= 2) {
                val box = BoundingBox.fromGeoPoints(all)
                val fit = { v.zoomToBoundingBox(box, false, (48 * density).toInt()); if (v.zoomLevelDouble > 17.0) v.controller.setZoom(17.0) }
                if (v.isLayoutOccurred) fit() else v.addOnFirstLayoutListener { _, _, _, _, _ -> fit() } // 크기가 정해진 뒤에 맞춘다
                fitted = true
            } else if (all.size == 1) {
                v.controller.setCenter(all[0]); fitted = true
            }
        }
        v.invalidate()
    }
}
