package com.habitcabbit

import android.Manifest
import android.app.TimePickerDialog
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val file = File(filesDir, "habits.json")
        setContent { MaterialTheme { HabitGridScreen(file) } }
    }
}

private val NAME_W = 132.dp
private val CELL = 34.dp
private val ROW_H = 56.dp   // taller than CELL so name + streak badge fit without clipping

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HabitGridScreen(file: File) {
    // today is stable for the session; recomputing on each recompose is fine and avoids a clock dep.
    val today = remember { LocalDate.now() }
    var weekView by remember { mutableStateOf(true) }
    var viewMonth by remember { mutableStateOf(YearMonth.from(today)) }  // which month the calendar shows
    var screen by remember { mutableStateOf("home") }                    // home | history | stats | settings | themes

    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    var mondayStart by remember { mutableStateOf(prefs.getBoolean("mondayStart", true)) }
    fun setMondayStart(v: Boolean) { mondayStart = v; prefs.edit().putBoolean("mondayStart", v).apply() }
    var nudgeOn by remember { mutableStateOf(prefs.getBoolean(Reminders.KEY_NUDGE_ON, false)) }
    var nudgeTime by remember { mutableStateOf(prefs.getString(Reminders.KEY_NUDGE_TIME, "20:00")!!) }
    // The 7 dates of the current week; start day follows the setting. Can cross a month boundary.
    val dates = remember(mondayStart) {
        val offset = if (mondayStart) today.dayOfWeek.value - 1 else today.dayOfWeek.value % 7
        val start = today.minusDays(offset.toLong())
        (0L..6L).map { start.plusDays(it) }
    }

    // neverEqualPolicy: toggling mutates a habit's done-set in place, so the new list is
    // structurally equal to the old one — default equality would skip recomposition.
    var habits by remember { mutableStateOf<List<Habit>>(HabitStore.load(file), neverEqualPolicy()) }
    var newName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Habit?>(null) }
    var renaming by remember { mutableStateOf<Habit?>(null) }
    var remindersFor by remember { mutableStateOf<Habit?>(null) }
    var showTipJar by remember { mutableStateOf(false) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    fun commit() {
        habits = habits.toList()          // new reference -> recompose
        HabitStore.save(file, habits)
        Reminders.sync(context, habits)
    }
    fun toggle(h: Habit, iso: String) {
        if (!h.done.remove(iso)) h.done.add(iso)
        commit()
    }
    // Manage actions. Archived habits stay in `habits` (history kept) but are hidden from the views.
    fun reorder(from: Int, to: Int) {
        if (from !in habits.indices || to !in habits.indices) return
        val list = habits.toMutableList()
        list.add(to, list.removeAt(from))
        habits = list; HabitStore.save(file, habits)
    }
    fun toggleArchive(h: Habit) { h.archived = !h.archived; commit() }
    fun rename(h: Habit, newName: String) {
        val n = newName.trim(); if (n.isEmpty()) return
        val list = habits.toMutableList()
        val i = list.indexOf(h)
        if (i >= 0) {
            list[i] = Habit(n, h.done, h.archived, h.reminders)
            habits = list; HabitStore.save(file, habits); Reminders.sync(context, habits)
        }
    }
    fun setReminders(h: Habit, times: List<String>) {
        val clean = times.distinct().sorted().take(3)
        val list = habits.toMutableList()
        val i = list.indexOf(h); if (i < 0) return
        list[i] = h.copy(reminders = clean.toMutableList())
        habits = list; HabitStore.save(file, habits); Reminders.sync(context, habits)
        if (clean.isNotEmpty() && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    fun setNudge(enabled: Boolean, time: String) {
        nudgeOn = enabled; nudgeTime = time
        Reminders.setGeneralNudge(context, enabled, time)
        if (enabled && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    // Only non-archived habits appear in the tracking views.
    val active = habits.filter { !it.archived }

    // Make sure alarms exist (e.g. after an app update or first run).
    LaunchedEffect(Unit) { Reminders.sync(context, habits); Reminders.syncGeneral(context) }

    // System Back returns to Home from any sub-screen; on Home it falls through to exit the app.
    BackHandler(enabled = screen != "home") { screen = "home" }

    val accent = MaterialTheme.colorScheme.primary
    val todayBg = accent.copy(alpha = 0.12f)
    var selectedName by remember { mutableStateOf<String?>(null) }

    // Backup via the Storage Access Framework — user picks the file, no storage permission needed.
    val exportBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)!!.use { it.write(HabitStore.toJson(habits).toByteArray()) }
        }.isSuccess
        Toast.makeText(context, if (ok) "Backup saved" else "Export failed", Toast.LENGTH_SHORT).show()
    }
    val importBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val msg = runCatching {
            val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }.decodeToString()
            val imported = HabitStore.fromJson(text)
            // Merge by name (union of completed dates) so a restore never clobbers current data.
            val byName = habits.associateBy { it.name }.toMutableMap()
            imported.forEach { imp ->
                val existing = byName[imp.name]
                if (existing != null) existing.done.addAll(imp.done) else byName[imp.name] = imp
            }
            habits = byName.values.toList()
            HabitStore.save(file, habits)
            "Imported ${imported.size} habits"
        }.getOrDefault("Not a Habit Cabbit backup")
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    }

    fun mon(d: java.time.LocalDate) = d.month.name.take(3).lowercase().replaceFirstChar { it.uppercase() }
    val gridTitle = if (weekView) {
        val a = dates.first(); val b = dates.last()
        if (a.month == b.month) "${mon(a)} ${a.dayOfMonth} – ${b.dayOfMonth}"
        else "${mon(a)} ${a.dayOfMonth} – ${mon(b)} ${b.dayOfMonth}"
    } else {
        "${viewMonth.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${viewMonth.year}"
    }
    val headerTitle = when (screen) {
        "history" -> "History"
        "stats" -> "Stats"
        "manage" -> "Manage Habits"
        "settings" -> "Settings"
        "themes" -> "Themes"
        "about" -> "About"
        else -> gridTitle
    }

    // Week view spreads its 7 cells edge-to-edge so left/right margins match.
    @Composable
    fun DayCells(modifier: Modifier, cell: @Composable (java.time.LocalDate) -> Unit) {
        Row(modifier, horizontalArrangement = Arrangement.SpaceBetween) { dates.forEach { cell(it) } }
    }

    Scaffold { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(headerTitle, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (screen == "home") {
                        TextButton(onClick = { weekView = !weekView }) {
                            Text(if (weekView) "Month" else "Week")
                        }
                    }
                    Box {
                        var menuOpen by remember { mutableStateOf(false) }
                        TextButton(onClick = { menuOpen = true }) { Text("☰", fontSize = 20.sp) }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            if (screen != "home") {
                                DropdownMenuItem(text = { Text("Home") }, onClick = { menuOpen = false; screen = "home" })
                            }
                            DropdownMenuItem(text = { Text("Manage Habits") }, onClick = { menuOpen = false; screen = "manage" })
                            DropdownMenuItem(text = { Text("History") }, onClick = { menuOpen = false; screen = "history" })
                            DropdownMenuItem(text = { Text("Stats") }, onClick = { menuOpen = false; screen = "stats" })
                            DropdownMenuItem(text = { Text("Settings") }, onClick = { menuOpen = false; screen = "settings" })
                            DropdownMenuItem(text = { Text("Themes") }, onClick = { menuOpen = false; screen = "themes" })
                            DropdownMenuItem(text = { Text("About") }, onClick = { menuOpen = false; screen = "about" })
                            DropdownMenuItem(text = { Text("Tip jar") }, onClick = { menuOpen = false; showTipJar = true })
                        }
                    }
                }
            }

            when (screen) {
              "history" -> HistoryScreen(Modifier.weight(1f), active, today) { ym ->
                  viewMonth = ym; weekView = false; screen = "home"
              }
              "stats" -> StatsScreen(Modifier.weight(1f), active, today)
              "manage" -> ManageScreen(
                  Modifier.weight(1f),
                  habits = habits,
                  onReorder = ::reorder,
                  onRename = { renaming = it },
                  onToggleArchive = ::toggleArchive,
                  onOpenReminders = { remindersFor = it },
                  onDelete = { pendingDelete = it },
              )
              "settings" -> SettingsScreen(
                  Modifier.weight(1f),
                  mondayStart = mondayStart,
                  onSetMondayStart = ::setMondayStart,
                  nudgeOn = nudgeOn,
                  nudgeTime = nudgeTime,
                  onNudgeChange = ::setNudge,
                  onExport = { exportBackup.launch("habit-cabbit-backup.json") },
                  onImport = { importBackup.launch(arrayOf("application/json")) },
              )
              "themes" -> Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
                  Text("Themes — coming soon", color = Color.Gray)
              }
              "about" -> AboutScreen(Modifier.weight(1f))
              else -> {
                if (weekView) {
                // Header: fixed name column + day numbers
                Row {
                    Box(Modifier.width(NAME_W))
                    DayCells(Modifier.weight(1f)) { date ->
                        val isToday = date == today
                        Box(
                            Modifier.size(CELL)
                                .then(if (isToday) Modifier.background(todayBg, RoundedCornerShape(6.dp)) else Modifier),
                            Alignment.Center
                        ) {
                            Text(
                                date.dayOfMonth.toString(), fontSize = 12.sp,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                color = if (isToday) accent else Color.Unspecified
                            )
                        }
                    }
                }

                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    active.forEach { h ->
                        val streak = HabitStore.streak(h.done, today)
                        Row(Modifier.height(ROW_H), verticalAlignment = Alignment.CenterVertically) {
                            Column(
                                Modifier.width(NAME_W).padding(end = 6.dp)
                            ) {
                                Text(h.name, fontSize = 15.sp, maxLines = 1)
                                if (streak > 0) Text("🔥 $streak", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = accent)
                            }
                            DayCells(Modifier.weight(1f)) { date ->
                                val iso = date.toString()
                                val done = iso in h.done
                                val isToday = date == today
                                Box(
                                    Modifier.size(CELL).padding(2.dp)
                                        .border(1.dp, if (isToday) accent else accent.copy(alpha = 0.3f))
                                        .background(if (done) accent else if (isToday) todayBg else Color.Transparent)
                                        .clickable { toggle(h, iso) },
                                    Alignment.Center
                                ) { if (done) Text("✓", color = Color.White, fontSize = 14.sp) }
                            }
                        }
                    }
                    if (active.isEmpty()) {
                        Text(
                            "Add a habit below to start tracking.",
                            Modifier.padding(16.dp), color = Color.Gray
                        )
                    }
                }
            } else {
                // Month view: pick one habit, show its full calendar (no horizontal scroll).
                val selected = active.find { it.name == selectedName } ?: active.firstOrNull()
                Column(Modifier.weight(1f)) {
                    if (selected == null) {
                        Text("Add a habit below to start tracking.", Modifier.padding(16.dp), color = Color.Gray)
                    } else {
                        // One-line dropdown selector; opens a scrollable list of all habits.
                        var expanded by remember { mutableStateOf(false) }
                        ExposedDropdownMenuBox(
                            expanded = expanded,
                            onExpandedChange = { expanded = it },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = selected.name, onValueChange = {},
                                readOnly = true, singleLine = true,
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                                modifier = Modifier.menuAnchor(MenuAnchorType.PrimaryNotEditable).fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                active.forEach { h ->
                                    DropdownMenuItem(
                                        text = { Text(h.name) },
                                        onClick = { selectedName = h.name; expanded = false }
                                    )
                                }
                            }
                        }
                        val streak = HabitStore.streak(selected.done, today)
                        Text(
                            if (streak > 0) "🔥 $streak day streak" else "No active streak",
                            fontSize = 13.sp, color = accent,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
                        )

                        // Weekday header; order follows the start-of-week setting.
                        val weekdays = if (mondayStart)
                            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
                        else listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
                        Row(Modifier.fillMaxWidth()) {
                            weekdays.forEach {
                                Box(Modifier.weight(1f), Alignment.Center) {
                                    Text(it, fontSize = 11.sp, color = Color.Gray)
                                }
                            }
                        }

                        // Calendar cells: leading blanks then each day, chunked into weeks.
                        val len = viewMonth.lengthOfMonth()
                        val dow = viewMonth.atDay(1).dayOfWeek.value            // Mon=1..Sun=7
                        val lead = if (mondayStart) dow - 1 else dow % 7
                        val cells = List(lead) { null } + (1..len).map { it }
                        val padded = cells + List((7 - cells.size % 7) % 7) { null }
                        padded.chunked(7).forEach { week ->
                            Row(Modifier.fillMaxWidth().height(48.dp)) {
                                week.forEach { day ->
                                    if (day == null) {
                                        Box(Modifier.weight(1f))
                                    } else {
                                        val date = viewMonth.atDay(day)
                                        val iso = date.toString()
                                        val done = iso in selected.done
                                        val isToday = date == today
                                        Box(
                                            Modifier.weight(1f).fillMaxHeight().padding(2.dp)
                                                .border(1.dp, if (isToday) accent else accent.copy(alpha = 0.3f))
                                                .background(if (done) accent else if (isToday) todayBg else Color.Transparent)
                                                .clickable { toggle(selected, iso) },
                                            Alignment.Center
                                        ) {
                                            Text(
                                                day.toString(), fontSize = 13.sp,
                                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                                color = if (done) Color.White else Color.Unspecified
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = newName, onValueChange = { newName = it },
                        placeholder = { Text("New habit") },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val n = newName.trim()
                            if (n.isNotEmpty()) { habits = habits + Habit(n); HabitStore.save(file, habits); newName = "" }
                        }
                    ) { Text("Add") }
                }
              } // end home branch
            } // end when(screen)
        }
    }

    renaming?.let { h ->
        var text by remember(h) { mutableStateOf(h.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename habit") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = { rename(h, text); renaming = null }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } }
        )
    }

    remindersFor?.let { h ->
        var times by remember(h) { mutableStateOf(h.reminders.toList()) }
        AlertDialog(
            onDismissRequest = { remindersFor = null },
            title = { Text("Reminders — ${h.name}") },
            text = {
                Column {
                    if (times.isEmpty()) Text("No reminders yet.", color = Color.Gray)
                    times.sorted().forEach { t ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(prettyTime(t), Modifier.weight(1f), fontSize = 16.sp)
                            TextButton(onClick = { times = times - t }) { Text("Remove") }
                        }
                    }
                    if (times.size < 3) {
                        TextButton(onClick = {
                            TimePickerDialog(
                                context,
                                { _, hh, mm ->
                                    val v = "%02d:%02d".format(hh, mm)
                                    if (v !in times) times = times + v
                                },
                                9, 0, false
                            ).show()
                        }) { Text("+ Add reminder") }
                    } else {
                        Text("Maximum 3 reminders.", fontSize = 12.sp, color = Color.Gray)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { setReminders(h, times); remindersFor = null }) { Text("Done") } },
            dismissButton = { TextButton(onClick = { remindersFor = null }) { Text("Cancel") } }
        )
    }

    if (showTipJar) {
        AlertDialog(
            onDismissRequest = { showTipJar = false },
            title = { Text("Tip jar") },
            text = { Text("Coming soon.") },
            confirmButton = { TextButton(onClick = { showTipJar = false }) { Text("OK") } }
        )
    }

    pendingDelete?.let { h ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete \"${h.name}\"?") },
            text = { Text("This removes the habit and its history.") },
            confirmButton = {
                TextButton(onClick = { habits = habits - h; HabitStore.save(file, habits); Reminders.sync(context, habits); pendingDelete = null }) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }
}

// History: Years -> Months -> tap a month to open its calendar.
@Composable
private fun HistoryScreen(
    modifier: Modifier,
    habits: List<Habit>,
    today: LocalDate,
    onOpenMonth: (YearMonth) -> Unit,
) {
    var year by remember { mutableStateOf<Int?>(null) }
    val years = remember(habits) {
        habits.flatMap { it.done }
            .mapNotNull { runCatching { LocalDate.parse(it).year }.getOrNull() }
            .toSortedSet().toList().asReversed()
            .ifEmpty { listOf(today.year) }
    }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        val y = year
        if (y == null) {
            years.forEach { yr ->
                val count = habits.sumOf { h -> h.done.count { it.startsWith("$yr-") } }
                Row(
                    Modifier.fillMaxWidth().clickable { year = yr }.padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("$yr", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("$count check-ins", fontSize = 13.sp, color = Color.Gray)
                }
                HorizontalDivider()
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "‹ Years", fontSize = 15.sp, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { year = null }
                )
                Text("$y", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            }
            (1..12).forEach { m ->
                val prefix = "%04d-%02d".format(y, m)
                val count = habits.sumOf { h -> h.done.count { it.startsWith(prefix) } }
                val name = YearMonth.of(y, m).month.name.lowercase().replaceFirstChar { it.uppercase() }
                Row(
                    Modifier.fillMaxWidth().clickable { onOpenMonth(YearMonth.of(y, m)) }.padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(name, fontSize = 16.sp)
                    Text(if (count > 0) "$count check-ins" else "—", fontSize = 13.sp, color = Color.Gray)
                }
                HorizontalDivider()
            }
        }
    }
}

// Stats: aggregate highlights across all habits.
@Composable
private fun StatsScreen(modifier: Modifier, habits: List<Habit>, today: LocalDate) {
    if (habits.isEmpty()) {
        Box(modifier.fillMaxWidth(), Alignment.Center) { Text("No habits yet.", color = Color.Gray) }
        return
    }
    val longestHabit = habits.maxByOrNull { HabitStore.longestStreak(it.done) }!!
    val longest = HabitStore.longestStreak(longestHabit.done)
    val perfect = HabitStore.perfectStreak(habits)
    val favorite = habits.maxByOrNull { it.done.size }!!
    val total = habits.sumOf { it.done.size }
    val active = habits.count { HabitStore.streak(it.done, today) > 0 }
    val currentHabit = habits.maxByOrNull { HabitStore.streak(it.done, today) }!!
    val current = HabitStore.streak(currentHabit.done, today)

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        StatCard("Longest streak", "$longest days", longestHabit.name)
        StatCard("Longest perfect streak", "$perfect days", "every habit on the same day")
        StatCard("Favorite habit", favorite.name, "${favorite.done.size} check-ins")
        StatCard(
            "Best current streak",
            if (current > 0) "$current days" else "none",
            if (current > 0) currentHabit.name else "start one today"
        )
        StatCard("Active streaks", "$active / ${habits.size}", "habits going right now")
        StatCard("Total check-ins", "$total", "across ${habits.size} habits")
    }
}

// Manage: drag to reorder (≡ handle), rename, archive (hide but keep history), or delete.
@Composable
private fun ManageScreen(
    modifier: Modifier,
    habits: List<Habit>,
    onReorder: (Int, Int) -> Unit,
    onRename: (Habit) -> Unit,
    onToggleArchive: (Habit) -> Unit,
    onOpenReminders: (Habit) -> Unit,
    onDelete: (Habit) -> Unit,
) {
    if (habits.isEmpty()) {
        Box(modifier.fillMaxWidth(), Alignment.Center) { Text("No habits yet.", color = Color.Gray) }
        return
    }
    val accent = MaterialTheme.colorScheme.primary
    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { from, to -> onReorder(from.index, to.index) }
    LazyColumn(modifier.fillMaxWidth(), state = listState) {
        items(habits, key = { it.name }) { h ->
            ReorderableItem(reorderState, key = h.name) { isDragging ->
                val bg = if (isDragging) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent
                Column(Modifier.background(bg)) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "≡", fontSize = 22.sp, color = Color.Gray,
                            modifier = Modifier.draggableHandle().padding(horizontal = 8.dp)
                        )
                        Column(Modifier.weight(1f)) {
                            Text(h.name, fontSize = 16.sp, color = if (h.archived) Color.Gray else Color.Unspecified)
                            if (h.archived) Text("Archived", fontSize = 11.sp, color = Color.Gray)
                        }
                        Text(
                            reminderSummary(h.reminders),
                            fontSize = 13.sp,
                            color = if (h.reminders.isNotEmpty()) accent else Color.Gray,
                            modifier = Modifier.clickable { onOpenReminders(h) }.padding(horizontal = 8.dp)
                        )
                        Box {
                            var open by remember { mutableStateOf(false) }
                            TextButton(onClick = { open = true }) { Text("⋯", fontSize = 20.sp) }
                            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                DropdownMenuItem(text = { Text("Rename") }, onClick = { open = false; onRename(h) })
                                DropdownMenuItem(text = { Text("Reminders…") }, onClick = { open = false; onOpenReminders(h) })
                                DropdownMenuItem(
                                    text = { Text(if (h.archived) "Unarchive" else "Archive") },
                                    onClick = { open = false; onToggleArchive(h) }
                                )
                                DropdownMenuItem(text = { Text("Delete") }, onClick = { open = false; onDelete(h) })
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

private val TIME_FMT = DateTimeFormatter.ofPattern("h:mm a")
private fun prettyTime(hhmm: String): String =
    runCatching { LocalTime.parse(hhmm).format(TIME_FMT) }.getOrDefault(hhmm)

private fun reminderSummary(times: List<String>): String = when (times.size) {
    0 -> "⏰"
    1 -> "⏰ ${prettyTime(times[0])}"
    else -> "⏰ ${prettyTime(times.min())} +${times.size - 1}"
}

// Settings: start-of-week choice + backup (export/import folded in from the menu).
@Composable
private fun SettingsScreen(
    modifier: Modifier,
    mondayStart: Boolean,
    onSetMondayStart: (Boolean) -> Unit,
    nudgeOn: Boolean,
    nudgeTime: String,
    onNudgeChange: (Boolean, String) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        SectionLabel("Start of week")
        Row(Modifier.padding(vertical = 4.dp)) {
            FilterChip(selected = mondayStart, onClick = { onSetMondayStart(true) }, label = { Text("Monday") })
            Spacer(Modifier.width(10.dp))
            FilterChip(selected = !mondayStart, onClick = { onSetMondayStart(false) }, label = { Text("Sunday") })
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Daily nudge")
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Remind me about unfinished habits", Modifier.weight(1f), fontSize = 15.sp)
            Switch(checked = nudgeOn, onCheckedChange = { onNudgeChange(it, nudgeTime) })
        }
        if (nudgeOn) {
            val t = LocalTime.parse(nudgeTime)
            Text(
                "Time — ${prettyTime(nudgeTime)}",
                fontSize = 14.sp, color = accent,
                modifier = Modifier.padding(vertical = 4.dp).clickable {
                    TimePickerDialog(
                        context,
                        { _, hh, mm -> onNudgeChange(true, "%02d:%02d".format(hh, mm)) },
                        t.hour, t.minute, false
                    ).show()
                }
            )
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Backup")
        Row(Modifier.padding(vertical = 4.dp)) {
            TextButton(onClick = onExport) { Text("Export") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = onImport) { Text("Import") }
        }
        Text(
            "Import merges by habit name — it never deletes your current data.",
            fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(top = 4.dp)
        )
    }
}

// About: version (read from PackageManager) + third-party license credits.
@Composable
private fun AboutScreen(modifier: Modifier) {
    val context = LocalContext.current
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text("Habit Cabbit", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Version $version", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(top = 2.dp))
        Text("A tiny habit tracker.", fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))

        Spacer(Modifier.height(20.dp))
        SectionLabel("Open-source licenses")
        LicenseRow("Reorderable", "sh.calvin.reorderable — Apache-2.0")
        LicenseRow("Jetpack Compose & AndroidX", "Google — Apache-2.0")
    }
}

@Composable
private fun LicenseRow(name: String, detail: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(name, fontSize = 15.sp)
        Text(detail, fontSize = 12.sp, color = Color.Gray)
    }
    HorizontalDivider()
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
}

@Composable
private fun StatCard(label: String, value: String, sub: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Text(label.uppercase(), fontSize = 11.sp, color = Color.Gray)
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text(sub, fontSize = 13.sp, color = Color.Gray)
    }
    HorizontalDivider()
}
