@file:OptIn(ExperimentalMaterial3Api::class)

package com.amir.chalachal

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

@Composable
fun rememberResumeTick(): Int {
    val owner = LocalLifecycleOwner.current
    var tick by remember { mutableIntStateOf(0) }
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

@Composable
fun App() {
    val ctx = LocalContext.current
    val tick = rememberResumeTick()
    val rv by Remote.version.collectAsState()
    val blocked = remember(rv, tick) { Remote.blocked(ctx) }
    var showSetup by remember { mutableStateOf(!Perm.allOk(ctx)) }
    if (blocked) {
        BlockedScreen()
    } else if (showSetup) {
        SetupScreen(onClose = { showSetup = false })
    } else {
        val needed = remember(tick, showSetup) { !Perm.allOk(ctx) }
        MainScaffold(setupNeeded = needed, onOpenSetup = { showSetup = true })
    }
}

// ------------------------------------------------------------------ সেটআপ

@Composable
fun SetupScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val resume = rememberResumeTick()
    var local by remember { mutableIntStateOf(0) }
    val fine = remember(resume, local) { Perm.fine(ctx) }
    val bg = remember(resume, local) { Perm.background(ctx) }
    val notif = remember(resume, local) { Perm.notif(ctx) }
    val battery = remember(resume, local) { Perm.battery(ctx) }
    val allOk = fine && bg && notif && battery

    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        local++
        TrackingService.start(ctx)
    }
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { local++ }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { local++ }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text(
            "চলাচল খাতা",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
        )
        Text("নিজে থেকে ট্র্যাকিং ঠিকমতো চালাতে নিচের ৪টি ধাপ সম্পন্ন করুন।")

        StepCard(
            "১. লোকেশন অনুমতি",
            "আপনি কোথায় আছেন তা জানতে।",
            fine, "অনুমতি দিন",
        ) {
            locLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
        StepCard(
            "২. \"সবসময়\" লোকেশন",
            "স্ক্রিন বন্ধ থাকলেও ট্র্যাক করতে। সেটিংসে \"Allow all the time\" বেছে নিন।",
            bg, "চালু করুন", enabled = fine,
        ) {
            if (Build.VERSION.SDK_INT >= 29) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
        StepCard(
            "৩. নোটিফিকেশন",
            "ট্র্যাকিং যে চালু আছে তা স্ট্যাটাস বারে দেখাতে।",
            notif, "অনুমতি দিন",
        ) {
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        StepCard(
            "৪. ব্যাটারি সীমা বন্ধ",
            "ফোন যেন ব্যাকগ্রাউন্ডে অ্যাপটি বন্ধ করে না দেয়।",
            battery, "ঠিক করুন",
        ) {
            try {
                ctx.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                )
            } catch (e: Exception) {
                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        OutlinedButton(
            onClick = {
                ctx.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))
                )
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("অ্যাপ সেটিংস খুলুন") }

        Button(onClick = onClose, enabled = fine, modifier = Modifier.fillMaxWidth()) {
            Text(if (allOk) "শুরু করুন" else "পরে করব, চালিয়ে যান")
        }
        Text(
            "গোপনীয়তা: আপনার ট্রিপের তথ্য শুধু আপনার ফোনেই থাকে। অ্যাপটি মাঝে মাঝে ইন্টারনেট থেকে শুধু \"চালু/বন্ধ\" ও নতুন সংস্করণের তথ্য যাচাই করে, আপনার কোনো তথ্য পাঠায় না।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "টিপ: Xiaomi / Realme / Oppo / Vivo ফোনে সেটিংস > ব্যাটারি > চলাচল খাতা > \"No restrictions\" দিন এবং Autostart চালু করুন, নইলে ফোন অ্যাপটি বন্ধ করে দিতে পারে।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun StepCard(
    title: String,
    desc: String,
    ok: Boolean,
    action: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
        ),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(desc, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(12.dp))
            if (ok) {
                Icon(Icons.Filled.Check, contentDescription = "ঠিক আছে", tint = MaterialTheme.colorScheme.primary)
            } else {
                Button(onClick = onClick, enabled = enabled) { Text(action) }
            }
        }
    }
}

// ------------------------------------------------------------------ মূল কাঠামো

@Composable
fun MainScaffold(setupNeeded: Boolean, onOpenSetup: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<Trip?>(null) }

    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 },
                    icon = { Icon(Icons.Filled.Home, contentDescription = null) },
                    label = { Text("আজ") },
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 },
                    icon = { Icon(Icons.Filled.DateRange, contentDescription = null) },
                    label = { Text("তারিখ") },
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 },
                    icon = { Icon(Icons.Filled.Menu, contentDescription = null) },
                    label = { Text("রিপোর্ট") },
                )
            }
        }
    ) { pad ->
        Box(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            when (tab) {
                0 -> HomeTab(setupNeeded, onOpenSetup) { detail = it }
                1 -> HistoryTab { detail = it }
                else -> ReportTab { detail = it }
            }
        }
    }
    detail?.let { t -> TripDialog(t) { detail = null } }
}

// ------------------------------------------------------------------ আজ

@Composable
fun HomeTab(setupNeeded: Boolean, onOpenSetup: () -> Unit, onTripClick: (Trip) -> Unit) {
    val ctx = LocalContext.current
    val tick by Store.changes.collectAsState()
    var trips by remember { mutableStateOf(emptyList<Trip>()) }
    var enabled by remember { mutableStateOf(Prefs.enabled(ctx)) }
    val today = remember(tick) { LocalDate.now() }
    val rv by Remote.version.collectAsState()
    val updateReady = remember(rv) { Remote.updateAvailable(ctx) }

    LaunchedEffect(tick) {
        trips = withContext(Dispatchers.IO) { Store.tripsForDate(LocalDate.now().toString()) }
    }
    val total = trips.sumOf { it.distanceM }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                Column(Modifier.padding(20.dp)) {
                    Text("${U.dateBn(today)} • ${U.weekdayBn(today)}", color = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(U.km(total), fontSize = 52.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text("কিমি আজ", color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
                    }
                    Text("${U.bn(trips.size.toString())} টি ট্রিপ", color = Color.White.copy(alpha = 0.85f))
                }
            }
        }
        if (updateReady) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "নতুন সংস্করণ এসেছে",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(8.dp))
                        UpdateAction(Modifier.fillMaxWidth())
                    }
                }
            }
        }
        if (setupNeeded) {
            item {
                Card(
                    onClick = onOpenSetup,
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3CD)),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFF8A6D00))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "সেটআপ অসম্পূর্ণ — ব্যাকগ্রাউন্ডে ট্র্যাকিং বন্ধ হয়ে যেতে পারে। ঠিক করতে ট্যাপ করুন।",
                            color = Color(0xFF5C4A00),
                        )
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("অটো ট্র্যাকিং", fontWeight = FontWeight.SemiBold)
                        Text(
                            if (enabled) "চালু — চলাচল নিজে থেকেই রেকর্ড হচ্ছে" else "বন্ধ — কোনো ট্রিপ রেকর্ড হবে না",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { on ->
                            enabled = on
                            Prefs.setEnabled(ctx, on)
                            if (on) TrackingService.start(ctx) else TrackingService.stop(ctx)
                        },
                    )
                }
            }
        }
        item {
            Text("আজকের ট্রিপ", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        if (trips.isEmpty()) {
            item {
                Text(
                    "আজ এখনো কোনো ট্রিপ রেকর্ড হয়নি। চলাচল শুরু করলে নিজে থেকেই যোগ হবে।",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(trips, key = { it.id }) { t -> TripCard(t, onTripClick) }
        }
    }
}

// ------------------------------------------------------------------ তারিখ

@Composable
fun HistoryTab(onTripClick: (Trip) -> Unit) {
    val tick by Store.changes.collectAsState()
    var date by remember { mutableStateOf(LocalDate.now()) }
    var showPicker by remember { mutableStateOf(false) }
    var trips by remember { mutableStateOf(emptyList<Trip>()) }

    LaunchedEffect(tick, date) {
        trips = withContext(Dispatchers.IO) { Store.tripsForDate(date.toString()) }
    }
    val total = trips.sumOf { it.distanceM }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { date = date.minusDays(1) }) { Text("◀") }
                Column(
                    Modifier
                        .weight(1f)
                        .clickable { showPicker = true },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(U.dateBn(date), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(
                        U.weekdayBn(date) + " • তারিখ বদলাতে ট্যাপ করুন",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = { date = date.plusDays(1) },
                    enabled = date.isBefore(LocalDate.now()),
                ) { Text("▶") }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("মোট দূরত্ব", color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(
                            "${U.bn(trips.size.toString())} টি ট্রিপ",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text(
                        "${U.km(total)} কিমি",
                        fontSize = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        }
        if (trips.isEmpty()) {
            item { Text("এই তারিখে কোনো ট্রিপ রেকর্ড নেই।", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(trips, key = { it.id }) { t -> TripCard(t, onTripClick) }
        }
    }

    if (showPicker) {
        val st = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    st.selectedDateMillis?.let {
                        val picked = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                        date = if (picked.isAfter(LocalDate.now())) LocalDate.now() else picked
                    }
                    showPicker = false
                }) { Text("ঠিক আছে") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("বাতিল") } },
        ) { DatePicker(state = st) }
    }
}

// ------------------------------------------------------------------ রিপোর্ট

@Composable
fun ReportTab(onTripClick: (Trip) -> Unit) {
    val ctx = LocalContext.current
    val tick by Store.changes.collectAsState()
    var ym by remember { mutableStateOf(YearMonth.now()) }
    var daily by remember { mutableStateOf(emptyList<Pair<String, Double>>()) }
    var cats by remember { mutableStateOf(emptyList<Pair<String, Double>>()) }

    LaunchedEffect(tick, ym) {
        val (d, c) = withContext(Dispatchers.IO) {
            Store.dailyTotals(ym.toString()) to Store.categoryTotals(ym.toString())
        }
        daily = d
        cats = c
    }
    val total = daily.sumOf { it.second }
    val maxM = (daily.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { ym = ym.minusMonths(1) }) { Text("◀") }
                Text(
                    U.monthName(ym.monthValue) + " " + U.bn(ym.year.toString()),
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(
                    onClick = { ym = ym.plusMonths(1) },
                    enabled = ym.isBefore(YearMonth.now()),
                ) { Text("▶") }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("মাসের মোট", color = Color.White.copy(alpha = 0.85f))
                        Text(
                            "${U.bn(daily.size.toString())} দিনে চলাচল",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                    Text("${U.km(total)} কিমি", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        }
        item {
            Button(onClick = { Export.csv(ctx, ym.toString()) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Share, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("CSV এক্সপোর্ট (Excel-এর জন্য)")
            }
        }
        if (cats.isNotEmpty()) {
            item { Text("ধরন অনুযায়ী", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
            items(cats, key = { "c_" + it.first }) { (name, m) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(name, Modifier.weight(1f))
                    Text("${U.km(m)} কিমি", fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item { Text("দিন অনুযায়ী", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        if (daily.isEmpty()) {
            item { Text("এই মাসে কোনো রেকর্ড নেই।", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        } else {
            items(daily, key = { it.first }) { (d, m) ->
                val ld = LocalDate.parse(d)
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            "${U.bn(ld.dayOfMonth.toString())} ${U.monthName(ld.monthValue)} • ${U.weekdayBn(ld)}",
                            Modifier.weight(1f),
                        )
                        Text("${U.km(m)} কিমি", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(
                        progress = { (m / maxM).toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------------ ট্রিপ কার্ড ও বিস্তারিত

@Composable
fun TripCard(t: Trip, onClick: (Trip) -> Unit) {
    Card(
        onClick = { onClick(t) },
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "${U.time(t.startMs)} – ${if (t.isActive) "চলমান" else U.time(t.endMs)}",
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    U.placeText(t.startPlace, t.startLat, t.startLon) + "  →  " +
                        U.placeText(t.endPlace, t.endLat, t.endLon),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    t.category + if (t.note.isNotBlank()) " • ${t.note}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(U.km(t.distanceM), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("কিমি", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun TripDialog(trip: Trip, onDismiss: () -> Unit) {
    var pts by remember(trip.id) { mutableStateOf(emptyList<Pt>()) }
    var note by remember(trip.id) { mutableStateOf(trip.note) }
    var cat by remember(trip.id) { mutableStateOf(trip.category) }
    var confirmDelete by remember(trip.id) { mutableStateOf(false) }

    LaunchedEffect(trip.id) { pts = withContext(Dispatchers.IO) { Store.points(trip.id) } }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ট্রিপের বিস্তারিত") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RouteCanvas(pts)
                Spacer(Modifier.height(12.dp))
                Text("${U.dateBn(LocalDate.parse(trip.date))} • ${U.time(trip.startMs)} – ${if (trip.isActive) "চলমান" else U.time(trip.endMs)}")
                Spacer(Modifier.height(4.dp))
                Text("দূরত্ব: ${U.km(trip.distanceM)} কিমি", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("থেকে: " + U.placeText(trip.startPlace, trip.startLat, trip.startLon))
                Text("পর্যন্ত: " + U.placeText(trip.endPlace, trip.endLat, trip.endLon))
                Spacer(Modifier.height(12.dp))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Cfg.categories.forEach { c ->
                        FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("নোট (কোথায়/কেন গেলেন)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                Store.updateNote(trip.id, note.trim(), cat)
                onDismiss()
            }) { Text("সংরক্ষণ") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = {
                    if (confirmDelete) {
                        Store.deleteTrip(trip.id)
                        onDismiss()
                    } else {
                        confirmDelete = true
                    }
                }) { Text(if (confirmDelete) "নিশ্চিত? মুছুন" else "মুছুন", color = Color(0xFFC62828)) }
                TextButton(onClick = onDismiss) { Text("বন্ধ") }
            }
        },
    )
}

@Composable
fun RouteCanvas(pts: List<Pt>, modifier: Modifier = Modifier) {
    val line = MaterialTheme.colorScheme.primary
    Canvas(
        modifier
            .fillMaxWidth()
            .height(180.dp)
            .background(Color(0xFFEAF2EC), RoundedCornerShape(12.dp))
    ) {
        if (pts.size < 2) return@Canvas
        val step = (pts.size / 400).coerceAtLeast(1)
        val p = pts.filterIndexed { i, _ -> i % step == 0 || i == pts.size - 1 }
        val kx = Math.cos(Math.toRadians(p.map { it.lat }.average()))
        val xs = p.map { it.lon * kx }
        val ys = p.map { it.lat }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()
        val pad = 16.dp.toPx()
        val spanX = maxOf(maxX - minX, 1e-7)
        val spanY = maxOf(maxY - minY, 1e-7)
        val sc = minOf((size.width - 2 * pad) / spanX, (size.height - 2 * pad) / spanY)
        val ox = (size.width - spanX * sc) / 2
        val oy = (size.height - spanY * sc) / 2
        fun pos(i: Int) = Offset(
            (ox + (xs[i] - minX) * sc).toFloat(),
            (size.height - (oy + (ys[i] - minY) * sc)).toFloat(),
        )
        val path = Path()
        for (i in p.indices) {
            val o = pos(i)
            if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y)
        }
        drawPath(path, line, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(Color(0xFF2E7D32), 7.dp.toPx(), pos(0))
        drawCircle(Color(0xFFC62828), 7.dp.toPx(), pos(p.size - 1))
    }
}

// ------------------------------------------------------------------ বন্ধ / আপডেট বাধ্যতামূলক স্ক্রিন

@Composable
fun BlockedScreen() {
    val ctx = LocalContext.current
    val rv by Remote.version.collectAsState()
    val forced = remember(rv) { Remote.forcedUpdate(ctx) }
    val msg = remember(rv) { Remote.message(ctx) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            if (forced) "আপডেট প্রয়োজন" else "অ্যাপ সাময়িকভাবে বন্ধ আছে",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            msg.ifBlank { if (forced) "চালিয়ে যেতে নতুন সংস্করণ ইনস্টল করুন।" else "এই অ্যাপ এখন বন্ধ রাখা হয়েছে।" },
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "আপনার রেকর্ড করা সব তথ্য ফোনে সুরক্ষিত আছে।",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        if (forced) {
            UpdateAction(Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
        }
        OutlinedButton(
            onClick = {
                busy = true
                scope.launch {
                    withContext(Dispatchers.IO) { Remote.refresh(ctx) }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (busy) "যাচাই হচ্ছে…" else "আবার যাচাই করুন") }
    }
}

// ------------------------------------------------------------------ অ্যাপের ভেতরেই আপডেট

@Composable
fun UpdateAction(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val st by Updater.state.collectAsState()
    Column(modifier) {
        when (st.phase) {
            1 -> {
                Text("ডাউনলোড হচ্ছে… ${U.bn(st.pct.toString())}%")
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { st.pct / 100f }, modifier = Modifier.fillMaxWidth())
            }
            2 -> {
                Button(onClick = { Updater.install(ctx) }, modifier = Modifier.fillMaxWidth()) { Text("ইনস্টল করুন") }
                Spacer(Modifier.height(6.dp))
                Text(
                    "ফোন অনুমতি চাইলে \"এই উৎস থেকে অনুমতি দিন\" চালু করে ফিরে এসে আবার \"ইনস্টল করুন\" চাপুন।",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            else -> {
                if (st.err.isNotBlank()) {
                    Text(st.err, color = Color(0xFFC62828), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                }
                Button(onClick = { Updater.start(ctx) }, modifier = Modifier.fillMaxWidth()) { Text("আপডেট ডাউনলোড করুন") }
                if (st.err.isNotBlank()) {
                    TextButton(onClick = { Remote.openUpdate(ctx) }) { Text("ব্রাউজার দিয়ে ডাউনলোড করুন") }
                }
            }
        }
    }
}
