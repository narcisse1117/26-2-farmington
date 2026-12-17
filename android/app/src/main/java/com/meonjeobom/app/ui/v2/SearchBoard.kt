package com.meonjeobom.app.ui.v2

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
import androidx.compose.material3.Text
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
import com.meonjeobom.app.data.Incident
import com.meonjeobom.app.data.IncidentStore
import com.meonjeobom.app.data.SearchBoard
import com.meonjeobom.app.data.Session
import com.meonjeobom.app.data.body
import com.meonjeobom.app.data.errorMessage
import com.meonjeobom.app.ui.theme.C
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

/**
 * 실종 '찾는 중'의 수색 현황판 (계획서 표 8 ④ 중재: 온 가족 실시간 위치 공유 및 수색 현황 브리핑).
 * 내 위치 공유는 이 사고 동안만, 앱을 켜 둔 동안만 1분마다 보낸다. 찾으면 서버가 바로 지운다.
 */
@SuppressLint("MissingPermission")
@Composable
fun SearchBoardCard(inc: Incident) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var board by remember(inc.incidentId) { mutableStateOf<SearchBoard?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var latest by remember { mutableStateOf<Location?>(null) }
    val me = Session.guardianId.value
    val sharing = board?.members?.any { it.me && it.sharing } == true

    // 10초마다 현황을 다시 읽는다 (형제 위치·찾아본 곳)
    LaunchedEffect(inc.incidentId) {
        while (true) {
            runCatching { IncidentStore.api.searchBoard(inc.incidentId, me) }.onSuccess { board = it; error = null }.onFailure { error = errorMessage(it) }
            delay(10_000)
        }
    }
    // 공유 중이면 휴대폰 위치를 받아 1분마다 보낸다
    DisposableEffect(sharing) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = LocationListener { latest = it }
        if (sharing && granted(context)) {
            listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
                .forEach { runCatching { lm.requestLocationUpdates(it, 30_000L, 10f, listener, Looper.getMainLooper()) } }
        }
        onDispose { runCatching { lm.removeUpdates(listener) } }
    }
    LaunchedEffect(sharing) {
        while (sharing) {
            latest?.let { l -> runCatching { IncidentStore.api.searchMe(inc.incidentId, body("guardianId" to me, "sharing" to true, "lat" to l.latitude, "lng" to l.longitude)) }.onSuccess { board = it } }
            delay(60_000)
        }
    }
    fun start() {
        scope.launch {
            val l = lastKnown(context)
            if (l == null) { error = "휴대폰 위치를 아직 못 받았어요 · 위치(GPS)를 켜고 다시 눌러 주세요"; return@launch }
            latest = l
            runCatching { IncidentStore.api.searchMe(inc.incidentId, body("guardianId" to me, "sharing" to true, "lat" to l.latitude, "lng" to l.longitude)) }
                .onSuccess { board = it; error = null; IncidentStore.refresh() }.onFailure { error = errorMessage(it) }
        }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) start() else error = "위치 권한이 있어야 공유할 수 있어요" }

    val b = board ?: return
    Card(color = C.BlueBg2) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("수색 현황판", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Ink, modifier = Modifier.weight(1f))
            val n = b.members.count { it.sharing }
            Chip(if (n == 0) "공유 중 없음" else "수색 중 ${n}명", if (n == 0) Tone.GRAY else Tone.BLUE)
        }
        if (b.senior.lat != null || b.members.any { it.lat != null }) {
            Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp))) { SearchMap(b) }
            Text("빨강 어머님 마지막 위치 · 파랑 가족 · 초록 찾아본 곳 · 회색 아직 · © OpenStreetMap", fontSize = 11.sp, color = C.Dim)
        } else b.senior.message?.let { P(it, 13) }

        // 가족
        b.members.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.name + (if (m.me) " (나)" else ""), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink)
                    P(listOfNotNull(m.role, if (m.sharing) (m.kmToSenior?.let { "마지막 위치에서 ${it}km" } ?: "위치 공유 중") + (m.at?.let { " · ${hhmm(it)}" } ?: "") else null)
                        .joinToString(" · ").ifEmpty { "위치 공유 안 함" }, 13)
                }
                if (m.sharing) Chip("공유", Tone.BLUE)
            }
        }
        SmallBtn(if (sharing) "내 위치 공유 끄기" else "내 위치 공유하며 찾기", {
            if (sharing) scope.launch {
                runCatching { IncidentStore.api.searchMe(inc.incidentId, body("guardianId" to me, "sharing" to false)) }.onSuccess { board = it; IncidentStore.refresh() }
            } else if (granted(context)) start()
            else ask.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }, Modifier.fillMaxWidth(), primary = !sharing)

        Divider()
        Text("찾아볼 곳", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = C.Ink)
        b.places.forEach { p ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(p.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (p.checked) C.GreenInk else C.Ink)
                    P(when {
                        p.checked -> "${p.by} · ${p.at?.let { hhmm(it) } ?: ""}" + (if (p.onSite) " · 현장 확인" else "")
                        p.suggest != null -> p.suggest
                        else -> "아직"
                    }, 13)
                }
                if (p.checked) Chip("봤어요", Tone.GREEN)
                else SmallBtn("여기 봤어요", {
                    scope.launch {
                        runCatching { IncidentStore.api.searchCheck(inc.incidentId, body("guardianId" to me, "place" to p.name)) }
                            .onSuccess { board = it; IncidentStore.refresh() }.onFailure { error = errorMessage(it) }
                    }
                }, primary = false)
            }
        }

        b.brief?.let {
            Divider()
            Text("중재 에이전트 브리핑" + (b.briefAt?.let { a -> " · ${hhmm(a)}" } ?: ""), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = C.Blue)
            P(it.substringAfter('\n'), 13, C.Sub)
        }
        error?.let { P(it, 13, C.RedInk) }
        P(b.note, 12, C.Dim)
    }
}

private fun granted(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

@SuppressLint("MissingPermission")
private fun lastKnown(context: Context): Location? {
    if (!granted(context)) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    return listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
}

private fun pin(fill: Int, size: Int): GradientDrawable = GradientDrawable().apply {
    shape = GradientDrawable.OVAL
    setColor(fill)
    setStroke(size / 6, android.graphics.Color.WHITE)
    setSize(size, size)
}

/** osmdroid: 어머님 마지막 위치(빨강) · 가족(파랑) · 찾아본 곳(초록) · 아직(회색) */
@Composable
private fun SearchMap(b: SearchBoard) {
    val context = LocalContext.current
    val view = remember {
        Configuration.getInstance().apply {
            userAgentValue = context.packageName
            osmdroidBasePath = context.cacheDir.resolve("osmdroid")
            osmdroidTileCache = context.cacheDir.resolve("osmdroid/tiles")
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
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
    AndroidView({ view }, Modifier.fillMaxWidth().height(260.dp)) { v ->
        v.overlays.clear()
        val d = context.resources.displayMetrics.density
        val pts = mutableListOf<GeoPoint>()
        fun mark(lat: Double, lng: Double, color: Int, size: Int, label: String) {
            val g = GeoPoint(lat, lng); pts += g
            v.overlays.add(Marker(v).apply {
                position = g; icon = pin(color, (size * d).toInt()); setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER); title = label
            })
        }
        b.places.forEach { p -> if (p.lat != null && p.lng != null) mark(p.lat, p.lng, if (p.checked) 0xFF16A34A.toInt() else 0xFF8B95A1.toInt(), 16, p.name) }
        b.members.forEach { m -> if (m.lat != null && m.lng != null) mark(m.lat, m.lng, 0xFF3182F6.toInt(), 22, m.name) }
        if (b.senior.lat != null && b.senior.lng != null) mark(b.senior.lat, b.senior.lng, 0xFFE42939.toInt(), 26, "마지막 위치")
        if (!fitted && pts.isNotEmpty()) {
            if (pts.size >= 2) {
                val box = BoundingBox.fromGeoPoints(pts)
                val fit = { v.zoomToBoundingBox(box, false, (40 * d).toInt()); if (v.zoomLevelDouble > 17.0) v.controller.setZoom(17.0) }
                if (v.isLayoutOccurred) fit() else v.addOnFirstLayoutListener { _, _, _, _, _ -> fit() }
            } else v.controller.setCenter(pts[0])
            fitted = true
        }
        v.invalidate()
    }
}
