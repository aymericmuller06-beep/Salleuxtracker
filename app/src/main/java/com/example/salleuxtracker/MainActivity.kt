package com.example.salleuxtracker

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.salleuxtracker.rest.Notifications
import com.example.salleuxtracker.rest.WorkoutService
import com.example.salleuxtracker.ui.ActiveWorkoutBar
import com.example.salleuxtracker.ui.AppIcon
import com.example.salleuxtracker.ui.EditWorkoutScreen
import com.example.salleuxtracker.ui.ExerciseDetailScreen
import com.example.salleuxtracker.ui.GymViewModel
import com.example.salleuxtracker.ui.HistoryScreen
import com.example.salleuxtracker.ui.ProfileScreen
import com.example.salleuxtracker.ui.RoutineEditorScreen
import com.example.salleuxtracker.ui.StatsScreen
import com.example.salleuxtracker.ui.TrainScreen
import com.example.salleuxtracker.ui.WorkoutDetailScreen
import com.example.salleuxtracker.ui.WorkoutScreen
import com.example.salleuxtracker.ui.theme.SalleuxTrackerTheme

class MainActivity : ComponentActivity() {
    private var openWorkout by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) openWorkout = intent.getBooleanExtra(OPEN_WORKOUT, false)
        setContent { SalleuxTrackerTheme { SalleuxTrackerApp(openWorkout, { openWorkout = false }) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(OPEN_WORKOUT, false)) openWorkout = true
    }

    companion object {
        const val OPEN_WORKOUT = "openWorkout"
    }
}

private enum class Tab(val label: String, @param:DrawableRes val icon: Int) {
    STATS("Stats", R.drawable.ic_chart),
    TRAIN("Séance", R.drawable.ic_fitness),
    HISTORY("Historique", R.drawable.ic_history),
    PROFILE("Profil", R.drawable.ic_person),
}

private val idArgument = listOf(navArgument("id") { type = NavType.LongType })
private val NavBackStackEntry.longId get() = arguments!!.getLong("id")

/** Tant qu'une séance est en cours, le service tourne ; il s'arrête de lui-même avec elle. */
@Composable
private fun BackgroundWorkout(vm: GymViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val active by vm.active.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) WorkoutService.start(context)
    }
    val id = active?.full?.workout?.id
    LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= 33 && !Notifications.allowed(context)) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { WorkoutService.start(context) }
    }
}

@Composable
fun SalleuxTrackerApp(openWorkout: Boolean, onOpened: () -> Unit, vm: GymViewModel = viewModel()) {
    val nav = rememberNavController()
    // popBackStack ciblé : un double appui ne peut pas dépiler l'accueil.
    val back: () -> Unit = { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    fun open(route: String) = nav.navigate(route) { launchSingleTop = true }

    BackgroundWorkout(vm)
    val active by vm.active.collectAsStateWithLifecycle()
    LaunchedEffect(openWorkout, active != null) {
        if (openWorkout && active != null) {
            nav.navigate("workout") { popUpTo("main"); launchSingleTop = true }
            onOpened()
        }
    }

    NavHost(nav, startDestination = "main") {
        composable("main") {
            val ready by vm.ready.collectAsStateWithLifecycle()
            if (!ready) return@composable
            var tab by rememberSaveable { mutableStateOf(Tab.STATS) }
            val history by vm.history.collectAsStateWithLifecycle()
            // Historique est grisé tant qu'il est vide.
            fun enabled(t: Tab) = t != Tab.HISTORY || history.isNotEmpty()
            val shown = if (enabled(tab)) tab else Tab.STATS
            NavigationSuiteScaffold(navigationSuiteItems = {
                Tab.entries.forEach {
                    item(
                        selected = it == shown, onClick = { tab = it }, enabled = enabled(it),
                        icon = { AppIcon(it.icon, null) }, label = { Text(it.label) },
                    )
                }
            }) {
                Column {
                    Box(Modifier.weight(1f)) {
                        when (shown) {
                            Tab.STATS -> StatsScreen(vm, { tab = Tab.TRAIN }, { tab = Tab.HISTORY }) { open("exercise/$it") }
                            Tab.TRAIN -> TrainScreen(vm, { open("workout") }) { open("routine/$it") }
                            Tab.HISTORY -> HistoryScreen(vm) { open("history/$it") }
                            Tab.PROFILE -> ProfileScreen(vm)
                        }
                    }
                    ActiveWorkoutBar(vm) { open("workout") }
                }
            }
        }
        composable("workout") {
            WorkoutScreen(vm, back) { id -> nav.navigate("history/$id") { popUpTo("main") } }
        }
        composable("routine/{id}", idArgument) { RoutineEditorScreen(vm, it.longId, back) }
        composable("history/{id}", idArgument) { e ->
            WorkoutDetailScreen(
                vm, e.longId, back, onExercise = { open("exercise/$it") }, onEdit = { open("edit/${e.longId}") },
                onWorkout = { nav.navigate("workout") { popUpTo("main") } },
            )
        }
        composable("edit/{id}", idArgument) { EditWorkoutScreen(vm, it.longId, back) }
        composable("exercise/{id}", idArgument) { ExerciseDetailScreen(vm, it.longId, back) }
    }
}
