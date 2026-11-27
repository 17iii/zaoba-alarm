package com.zaoba.alarm

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 100)
        }

        setContent {
            ZaobaTheme { AppRoot() }
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch { AlarmScheduler.rescheduleAll(applicationContext) }
    }
}

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val view = LocalView.current

    // 状态栏/导航栏图标跟着主题走 —— 亮色模式下白图标会看不见
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !Palette.dark
            isAppearanceLightNavigationBars = !Palette.dark
        }
        // 窗口背景也要跟着换，否则亮色模式下屏幕四角会露出深色底
        window.setBackgroundDrawable(ColorDrawable(BgDeep.toArgb()))
    }

    var tab by remember { mutableIntStateOf(0) }
    var alarms by remember { mutableStateOf<List<Alarm>>(emptyList()) }
    var courses by remember { mutableStateOf<List<Course>>(emptyList()) }
    var settings by remember { mutableStateOf(AppSettings()) }

    var showAlarmEditor by remember { mutableStateOf(false) }
    var editingAlarm by remember { mutableStateOf<Alarm?>(null) }
    var prefillCourse by remember { mutableStateOf<Course?>(null) }

    var showCourseEditor by remember { mutableStateOf(false) }
    var editingCourse by remember { mutableStateOf<Course?>(null) }

    suspend fun reload() {
        alarms = Store.loadAlarms(ctx)
        courses = Store.loadCourses(ctx)
        settings = Store.loadSettings(ctx)
    }

    LaunchedEffect(Unit) {
        reload()
        Palette.mode = settings.themeMode
        Palette.scheme = settings.themeScheme
        AlarmScheduler.rescheduleAll(ctx)
    }

    fun closeAlarmEditor() {
        showAlarmEditor = false
        editingAlarm = null
        prefillCourse = null
    }

    fun closeCourseEditor() {
        showCourseEditor = false
        editingCourse = null
    }

    fun saveAlarm(a: Alarm) {
        scope.launch {
            val next = if (alarms.any { it.id == a.id }) {
                alarms.map { if (it.id == a.id) a else it }
            } else alarms + a
            Store.saveAlarms(ctx, next)
            if (a.enabled) AlarmScheduler.schedule(ctx, a, settings.semesterStart)
            else AlarmScheduler.cancel(ctx, a.id)
            reload()
        }
    }

    fun deleteAlarm(id: String) {
        scope.launch {
            Store.saveAlarms(ctx, alarms.filter { it.id != id })
            AlarmScheduler.cancel(ctx, id)
            reload()
        }
    }

    fun saveCourse(c: Course) {
        scope.launch {
            val next = if (courses.any { it.id == c.id }) {
                courses.map { if (it.id == c.id) c else it }
            } else courses + c
            Store.saveCourses(ctx, next)
            reload()
        }
    }

    fun deleteCourse(id: String) {
        scope.launch {
            Store.saveCourses(ctx, courses.filter { it.id != id })
            val fixed = alarms.map { a ->
                if (id in a.courseIds) a.copy(courseIds = a.courseIds - id) else a
            }
            if (fixed != alarms) {
                Store.saveAlarms(ctx, fixed)
                fixed.filter { it.enabled }.forEach {
                    AlarmScheduler.schedule(ctx, it, settings.semesterStart)
                }
            }
            reload()
        }
    }

    // 只有「有课」模式才算挂在这门课上，没课模式即使残留 courseIds 也不标
    val alarmCount = remember(alarms) {
        alarms.filter { it.strictMode }
            .flatMap { a -> a.courseIds }
            .groupingBy { it }
            .eachCount()
    }

    // 编辑页是同页状态，不拦返回键就会直接退出 App 回桌面
    BackHandler(enabled = showAlarmEditor) { closeAlarmEditor() }
    BackHandler(enabled = showCourseEditor) { closeCourseEditor() }

    when {
        showAlarmEditor -> AlarmEditor(
            initial = editingAlarm,
            prefillCourse = prefillCourse,
            courses = courses,
            periodRanges = settings.periodRanges,
            semesterStart = settings.semesterStart,
            onDismiss = { closeAlarmEditor() },
            onSave = {
                saveAlarm(it)
                closeAlarmEditor()
            },
            onDelete = editingAlarm?.let { a ->
                {
                    deleteAlarm(a.id)
                    closeAlarmEditor()
                }
            }
        )

        showCourseEditor -> CourseEditor(
            initial = editingCourse,
            periodRanges = settings.periodRanges,
            linkedAlarmCount = editingCourse?.let { alarmCount[it.id] ?: 0 } ?: 0,
            onDismiss = { closeCourseEditor() },
            onSave = { saveCourse(it); closeCourseEditor() },
            onDelete = editingCourse?.let { c ->
                {
                    deleteCourse(c.id)
                    closeCourseEditor()
                }
            },
            onMakeAlarm = { c ->
                closeCourseEditor()
                editingAlarm = null
                prefillCourse = c
                showAlarmEditor = true
            }
        )

        else -> Scaffold(
            containerColor = BgDeep,
            bottomBar = {
                NavigationBar(containerColor = Surface1) {
                    NavigationBarItem(
                        selected = tab == 0,
                        onClick = { tab = 0 },
                        icon = { Icon(painterResource(R.drawable.ic_tab_alarm), contentDescription = null) },
                        label = { Text("闹钟", fontSize = 11.sp) },
                        colors = navColors()
                    )
                    NavigationBarItem(
                        selected = tab == 1,
                        onClick = { tab = 1 },
                        icon = { Icon(painterResource(R.drawable.ic_tab_table), contentDescription = null) },
                        label = { Text("课表", fontSize = 11.sp) },
                        colors = navColors()
                    )
                    NavigationBarItem(
                        selected = tab == 2,
                        onClick = { tab = 2 },
                        icon = { Icon(painterResource(R.drawable.ic_tab_settings), contentDescription = null) },
                        label = { Text("设置", fontSize = 11.sp) },
                        colors = navColors()
                    )
                }
            },
            floatingActionButton = {
                when (tab) {
                    0 -> FloatingActionButton(
                        onClick = {
                            editingAlarm = null
                            prefillCourse = null
                            showAlarmEditor = true
                        },
                        containerColor = Brand,
                        contentColor = BgDeep
                    ) { Icon(Icons.Default.Add, contentDescription = "添加闹钟") }

                    1 -> FloatingActionButton(
                        onClick = {
                            editingCourse = null
                            showCourseEditor = true
                        },
                        containerColor = Brand,
                        contentColor = BgDeep
                    ) { Icon(Icons.Default.Add, contentDescription = "添加课程") }
                }
            }
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    0 -> HomeScreen(
                        alarms = alarms,
                        courses = courses,
                        settings = settings,
                        onToggle = { a, on -> saveAlarm(a.copy(enabled = on)) },
                        onEdit = { editingAlarm = it; prefillCourse = null; showAlarmEditor = true }
                    )

                    1 -> TimetableScreen(
                        courses = courses,
                        settings = settings,
                        alarmCount = alarmCount,
                        onEditCourse = { editingCourse = it; showCourseEditor = true }
                    )

                    2 -> SettingsScreen(
                        settings = settings,
                        onSave = { s ->
                            // 主题先应用，让用户立刻看到效果，再落盘
                            Palette.mode = s.themeMode
                            Palette.scheme = s.themeScheme
                            scope.launch {
                                Store.saveSettings(ctx, s)
                                reload()
                                AlarmScheduler.rescheduleAll(ctx)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun navColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = BgDeep,
    selectedTextColor = Brand,
    indicatorColor = Brand,
    unselectedIconColor = TextFaint,
    unselectedTextColor = TextFaint
)
