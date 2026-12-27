package com.anand.cueprompter

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.anand.cueprompter.data.ScriptItem
import com.anand.cueprompter.data.ScrollMode
import com.anand.cueprompter.overlay.FloatingPrompterService
import com.anand.cueprompter.ui.MainViewModel
import com.anand.cueprompter.ui.screens.PrompterStudioScreen
import com.anand.cueprompter.ui.screens.ScriptEditorScreen
import com.anand.cueprompter.ui.screens.ScriptLibraryScreen
import com.anand.cueprompter.ui.theme.CueTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            CueTheme {
                val vm: MainViewModel = viewModel()
                val navController = rememberNavController()
                val scripts by vm.filteredScripts.collectAsState()
                val searchQuery by vm.searchQuery.collectAsState()
                val settings by vm.settings.collectAsState()

                var pendingStudioId by remember { mutableStateOf<String?>(null) }
                var pendingOverlayScript by remember { mutableStateOf<ScriptItem?>(null) }

                fun launchOverlayNow(script: ScriptItem) {
                    if (!Settings.canDrawOverlays(this@MainActivity)) {
                        Toast.makeText(
                            this@MainActivity,
                            "Enable 'Display over other apps' for Cue to float over your camera",
                            Toast.LENGTH_LONG
                        ).show()
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                        startActivity(intent)
                        return
                    }
                    FloatingPrompterService.start(
                        context = this@MainActivity,
                        scriptBody = script.body,
                        fontSizeSp = settings.fontSizeSp.coerceAtMost(28f),
                        voiceMode = settings.scrollMode == ScrollMode.VOICE_FOLLOW,
                        wpm = settings.wpm
                    )
                    Toast.makeText(
                        this@MainActivity,
                        "Floating prompter active! Open your stock Camera app.",
                        Toast.LENGTH_LONG
                    ).show()
                    moveTaskToBack(true)
                }

                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { grants ->
                    val camOk = grants[Manifest.permission.CAMERA] == true ||
                        hasPermission(Manifest.permission.CAMERA)
                    val micOk = grants[Manifest.permission.RECORD_AUDIO] == true ||
                        hasPermission(Manifest.permission.RECORD_AUDIO)
                    pendingOverlayScript?.let { script ->
                        pendingOverlayScript = null
                        if (micOk) {
                            launchOverlayNow(script)
                        } else {
                            Toast.makeText(
                                this,
                                "Microphone permission is needed for Voice-Follow Float mode",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        return@rememberLauncherForActivityResult
                    }
                    if (camOk && micOk) {
                        pendingStudioId?.let { id ->
                            pendingStudioId = null
                            navController.navigate("studio/$id")
                        }
                    } else {
                        Toast.makeText(
                            this,
                            "Camera and Microphone permissions are needed for Studio mode",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }

                fun openStudio(script: ScriptItem) {
                    val required = buildList {
                        add(Manifest.permission.CAMERA)
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                    val missing = required.filterNot { hasPermission(it) }
                    if (missing.isEmpty()) {
                        navController.navigate("studio/${script.id}")
                    } else {
                        pendingStudioId = script.id
                        permissionLauncher.launch(missing.toTypedArray())
                    }
                }

                fun openFloatingOverlay(script: ScriptItem) {
                    if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
                        pendingOverlayScript = script
                        permissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                        return
                    }
                    launchOverlayNow(script)
                }

                NavHost(navController = navController, startDestination = "library") {
                    composable("library") {
                        ScriptLibraryScreen(
                            scripts = scripts,
                            searchQuery = searchQuery,
                            settings = settings,
                            onSearchChange = vm::updateSearch,
                            onCreateNew = { navController.navigate("editor/new") },
                            onEditScript = { navController.navigate("editor/${it.id}") },
                            onDeleteScript = { vm.deleteScript(it.id) },
                            onLaunchStudio = { openStudio(it) },
                            onLaunchOverlay = { openFloatingOverlay(it) },
                            onToggleScrollMode = vm::toggleScrollMode
                        )
                    }

                    composable(
                        route = "editor/{scriptId}",
                        arguments = listOf(navArgument("scriptId") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val rawId = backStackEntry.arguments?.getString("scriptId")
                        val existing = if (rawId == "new") null else vm.getScriptById(rawId)
                        ScriptEditorScreen(
                            initialScript = existing,
                            wpm = settings.wpm,
                            onBack = { navController.popBackStack() },
                            onSave = { title, body ->
                                vm.saveScript(existing?.id, title, body) {
                                    navController.popBackStack()
                                }
                            },
                            onSaveAndPrompt = { title, body ->
                                vm.saveScript(existing?.id, title, body) { saved ->
                                    navController.popBackStack()
                                    openStudio(saved)
                                }
                            }
                        )
                    }

                    composable(
                        route = "studio/{scriptId}",
                        arguments = listOf(navArgument("scriptId") { type = NavType.StringType })
                    ) { backStackEntry ->
                        val id = backStackEntry.arguments?.getString("scriptId")
                        val script = vm.getScriptById(id)
                        if (script != null) {
                            PrompterStudioScreen(
                                script = script,
                                settings = settings,
                                onBack = { navController.popBackStack() },
                                onLaunchOverlay = { openFloatingOverlay(script) },
                                onUpdateSettings = vm::updateSettings,
                                onToggleScrollMode = vm::toggleScrollMode,
                                onCycleAspect = vm::cycleAspectPreset
                            )
                        }
                    }
                }
            }
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
}
