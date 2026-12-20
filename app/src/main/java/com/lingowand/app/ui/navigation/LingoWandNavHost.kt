package com.lingowand.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lingowand.app.AppContainer
import com.lingowand.app.features.camera.CameraTranslateScreen
import com.lingowand.app.features.camera.CameraTranslateViewModel
import com.lingowand.app.features.common.FeatureIntegrationScreen
import com.lingowand.app.features.dictionary.DictionaryScreen
import com.lingowand.app.features.dictionary.DictionaryViewModel
import com.lingowand.app.features.floatingwand.FloatingWandSettingsScreen
import com.lingowand.app.features.floatingwand.FloatingWandViewModel
import com.lingowand.app.features.history.HistoryScreen
import com.lingowand.app.features.history.HistoryViewModel
import com.lingowand.app.features.home.HomeScreen
import com.lingowand.app.features.home.HomeViewModel
import com.lingowand.app.features.image.ImageOcrScreen
import com.lingowand.app.features.image.ImageOcrViewModel
import com.lingowand.app.features.modelmanager.ModelManagerScreen
import com.lingowand.app.features.modelmanager.ModelManagerViewModel
import com.lingowand.app.features.pdf.PdfTranslateScreen
import com.lingowand.app.features.pdf.PdfTranslateViewModel
import com.lingowand.app.features.settings.PrivacySettingsScreen
import com.lingowand.app.features.settings.SettingsScreen
import com.lingowand.app.features.settings.SettingsViewModel
import com.lingowand.app.features.translator.TranslateScreen
import com.lingowand.app.features.translator.TranslateViewModel
import com.lingowand.app.features.voice.VoiceTranslateScreen
import com.lingowand.app.features.voice.VoiceTranslateViewModel

@Composable
fun LingoWandAppShell(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val currentRoute = currentDestination?.route

    val showBottomBar = TopLevelDestination.entries.any { dest ->
        currentRoute == dest.route || currentRoute?.startsWith("${dest.route}?") == true
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopLevelDestination.entries.forEach { destination ->
                        val selected = currentDestination?.hierarchy?.any { navDest ->
                            val route = navDest.route ?: return@any false
                            route == destination.route || route.startsWith("${destination.route}?")
                        } == true

                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(destination.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(destination.icon, contentDescription = destination.label) },
                            label = { Text(destination.label) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = LingoWandRoutes.HOME,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(LingoWandRoutes.HOME) {
                val vm: HomeViewModel = viewModel(
                    factory = HomeViewModel.factory(
                        translationRepository = container.translationRepository,
                        modelRepository = container.modelRepository,
                        historyRepository = container.historyRepository,
                        preferencesRepository = container.preferencesRepository,
                    ),
                )
                HomeScreen(
                    viewModel = vm,
                    onOpenTranslate = { prefill ->
                        navController.navigate(LingoWandRoutes.translateRoute(prefill))
                    },
                    onOpenImageOcr = { navController.navigate(LingoWandRoutes.IMAGE_OCR) },
                    onOpenCamera = { navController.navigate(LingoWandRoutes.CAMERA) },
                    onOpenFloatingWand = { navController.navigate(LingoWandRoutes.FLOATING_WAND_SETTINGS) },
                    onOpenPdf = { navController.navigate(LingoWandRoutes.PDF_TRANSLATE) },
                    onOpenVoice = { navController.navigate(LingoWandRoutes.VOICE_TRANSLATE) },
                    onOpenDictionary = { navController.navigate(LingoWandRoutes.DICTIONARY) },
                    onOpenHistory = { navController.navigate(LingoWandRoutes.HISTORY) },
                    onOpenModelManager = { navController.navigate(LingoWandRoutes.MODEL_MANAGER) },
                )
            }

            composable(
                route = LingoWandRoutes.TRANSLATE_WITH_ARG,
                arguments = listOf(
                    navArgument("text") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val vm: TranslateViewModel = viewModel(
                    factory = TranslateViewModel.factory(
                        translationRepository = container.translationRepository,
                        historyRepository = container.historyRepository,
                        preferencesRepository = container.preferencesRepository,
                    ),
                )
                val prefill = entry.arguments?.getString("text").orEmpty()
                TranslateScreen(
                    viewModel = vm,
                    initialText = prefill,
                    onOpenModelManager = { navController.navigate(LingoWandRoutes.MODEL_MANAGER) },
                )
            }

            composable(LingoWandRoutes.CAMERA) {
                val vm: CameraTranslateViewModel = viewModel(
                    factory = CameraTranslateViewModel.factory(
                        ocrPipeline = container.hybridOcrPipeline,
                        translationRepository = container.translationRepository,
                        historyRepository = container.historyRepository,
                        preferencesRepository = container.preferencesRepository,
                    ),
                )
                CameraTranslateScreen(
                    viewModel = vm,
                    onOpenModelManager = { navController.navigate(LingoWandRoutes.MODEL_MANAGER) },
                )
            }

            composable(LingoWandRoutes.HISTORY) {
                val vm: HistoryViewModel = viewModel(
                    factory = HistoryViewModel.factory(container.historyRepository),
                )
                HistoryScreen(viewModel = vm)
            }

            composable(LingoWandRoutes.SETTINGS) {
                val vm: SettingsViewModel = viewModel(
                    factory = SettingsViewModel.factory(container.preferencesRepository),
                )
                SettingsScreen(
                    viewModel = vm,
                    onOpenModelManager = { navController.navigate(LingoWandRoutes.MODEL_MANAGER) },
                    onOpenFloatingWandSettings = { navController.navigate(LingoWandRoutes.FLOATING_WAND_SETTINGS) },
                    onOpenPrivacySettings = { navController.navigate(LingoWandRoutes.PRIVACY_SETTINGS) },
                )
            }

            composable(LingoWandRoutes.IMAGE_OCR) {
                val vm: ImageOcrViewModel = viewModel(
                    factory = ImageOcrViewModel.factory(
                        bitmapLoader = container.imageBitmapLoader,
                        ocrPipeline = container.hybridOcrPipeline,
                        translationRepository = container.translationRepository,
                        historyRepository = container.historyRepository,
                        preferencesRepository = container.preferencesRepository,
                    ),
                )
                ImageOcrScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenModelManager = { navController.navigate(LingoWandRoutes.MODEL_MANAGER) },
                )
            }

            composable(LingoWandRoutes.PDF_TRANSLATE) {
                val vm: PdfTranslateViewModel = viewModel(
                    factory = PdfTranslateViewModel.factory(
                        processor = container.pdfDocumentProcessor,
                        translationRepository = container.translationRepository,
                        historyRepository = container.historyRepository,
                        preferencesRepository = container.preferencesRepository,
                    ),
                )
                PdfTranslateScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenModelManager = { navController.navigate(LingoWandRoutes.MODEL_MANAGER) },
                )
            }

            composable(LingoWandRoutes.VOICE_TRANSLATE) {
                val vm: VoiceTranslateViewModel = viewModel(
                    factory = VoiceTranslateViewModel.factory(
                        application = container.application,
                        translationRepository = container.translationRepository,
                        historyRepository = container.historyRepository,
                        preferencesRepository = container.preferencesRepository,
                        ttsPlayer = container.offlineTtsPlayer,
                    ),
                )
                VoiceTranslateScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenModelManager = { navController.navigate(LingoWandRoutes.MODEL_MANAGER) },
                )
            }

            composable(LingoWandRoutes.DICTIONARY) {
                val vm: DictionaryViewModel = viewModel(
                    factory = DictionaryViewModel.factory(
                        repository = container.dictionaryRepository,
                        ttsPlayer = container.offlineTtsPlayer,
                    ),
                )
                DictionaryScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(LingoWandRoutes.MODEL_MANAGER) {
                val vm: ModelManagerViewModel = viewModel(
                    factory = ModelManagerViewModel.factory(container.modelRepository),
                )
                ModelManagerScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(LingoWandRoutes.FLOATING_WAND_SETTINGS) {
                val vm: FloatingWandViewModel = viewModel(
                    factory = FloatingWandViewModel.factory(
                        wandStateRepository = container.floatingWandStateRepository,
                        preferencesRepository = container.preferencesRepository,
                    ),
                )
                FloatingWandSettingsScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(LingoWandRoutes.PRIVACY_SETTINGS) {
                PrivacySettingsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
