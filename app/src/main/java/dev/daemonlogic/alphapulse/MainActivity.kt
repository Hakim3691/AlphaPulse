package dev.daemonlogic.alphapulse

/**
 * The app's front door.
 *
 * Creates the main screen, asks for notification permission on Android 13+,
 * and starts the always-on background engine so forecasts keep running when the
 * screen is off.
 *
 * Spec Ref: §39 User Interface, §24 Persistent Background Engine
 */

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.FrameMetrics
import android.view.Window
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.alphapulse.billing.SimulatedTraderManager
import com.alphapulse.contract.ModuleInstallState
import dev.daemonlogic.alphapulse.data.local.SharedPreferencesPaperTrialEvidenceStore
import dev.daemonlogic.alphapulse.data.model.WorkManagerScheduler
import dev.daemonlogic.alphapulse.engine.proactive.BaseViewHealthMonitor
import dev.daemonlogic.alphapulse.engine.proactive.ProactiveEvidenceRuntime
import dev.daemonlogic.alphapulse.service.AlphaPulseService
import dev.daemonlogic.alphapulse.ui.AlphaPulseScreen
import dev.daemonlogic.alphapulse.ui.AppShell
import dev.daemonlogic.alphapulse.ui.MainViewModel
import dev.daemonlogic.alphapulse.ui.ProactiveWorkspaceScreen
import dev.daemonlogic.alphapulse.ui.WorkspaceSelectionStore
import dev.daemonlogic.alphapulse.ui.theme.MyApplicationTheme
import dev.daemonlogic.alphapulse.ui.viewmodel.AlphaPulseViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: AlphaPulseViewModel by viewModels()

    /**
     * C-62: the workspace's campaign engine lives in this activity too.
     *
     * It is created lazily — only the installed branch below touches it — so the paid
     * engine is still not mounted for an unentitled user, and the AlphaPulse screen is
     * never given it (C-22/C-33).
     */
    private val workspaceViewModel: MainViewModel by viewModels()

    /**
     * §38 base-view evidence: rendered frame durations of the analysis screen. The
     * observation is recorded into the same process tracker the staging gate reads, and
     * it is persisted, so a relaunch cannot silently forget that the base view regressed.
     */
    private val baseViewHealth = BaseViewHealthMonitor()
    private val frameMetricsHandler by lazy { Handler(Looper.getMainLooper()) }
    private val frameMetricsListener = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        val durationMs = metrics.getMetric(FrameMetrics.TOTAL_DURATION) / 1_000_000.0
        val observation = baseViewHealth.recordFrame(durationMs)
            ?: return@OnFrameMetricsAvailableListener
        ProactiveEvidenceRuntime.runner(
            SharedPreferencesPaperTrialEvidenceStore(applicationContext)
        ).recordBaseViewObservation(observation.regressionDetected)
    }

    /**
     * Phase 1 D5: the offline Play Billing / SplitInstall emulation.
     *
     * One manager per activity, so the entitlement it restores is the same one the
     * shell renders and the tab injection reads.
     */
    private val traderManager by lazy { SimulatedTraderManager(applicationContext) }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        startAlphaPulseService()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // v1.1.3: schedule the midnight (00:00 local) background training pass.
        WorkManagerScheduler.scheduleMidnightTraining(applicationContext)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                startAlphaPulseService()
            }
        } else {
            startAlphaPulseService()
        }

        setContent {
            MyApplicationTheme {
                // C-76: the service streams the coin the screen has selected. The selection
                // is restored by the view model, so it is wired here instead of at boot;
                // the persisted value only seeds the very first start.
                val alphaPulseState by viewModel.uiState.collectAsStateWithLifecycle()
                LaunchedEffect(alphaPulseState.selectedSymbol) {
                    val symbol = alphaPulseState.selectedSymbol
                    if (symbol.isNotBlank()) {
                        AlphaPulseService.start(applicationContext, symbol)
                    }
                }

                val installState by traderManager.installState.collectAsStateWithLifecycle()
                val downloadProgress by traderManager.downloadProgress.collectAsStateWithLifecycle()

                if (installState == ModuleInstallState.INSTALLED) {
                    // C-62: one host. The workspace renders in this activity, over the
                    // same AlphaPulse view model and the campaign engine, so switching a
                    // tab is a state change — not a new activity with a second boot, a
                    // second view model and a lost forecast.
                    ProactiveWorkspaceScreen(
                        viewModel = workspaceViewModel,
                        alphaPulseViewModel = viewModel
                    )
                } else {
                    AppShell(
                        installState = installState,
                        downloadProgress = downloadProgress,
                        onUnlockTrader = {
                            if (installState == ModuleInstallState.NOT_INSTALLED ||
                                installState == ModuleInstallState.ENTITLEMENT_REQUIRED
                            ) {
                                // The simulated Play sheet persists the entitlement and
                                // starts the download progression.
                                traderManager.requestPurchaseSimulation(this@MainActivity) { }
                            } else {
                                traderManager.startDynamicDownloadSimulation()
                            }
                        },
                        // The installed workspace is this same composition now, so the
                        // bar never launches a second host; the VIP slot only appears
                        // before installation, where it is inert by design.
                        onTraderTab = {},
                        onSelectTab = { }
                    ) { scrollState ->
                        AlphaPulseScreen(viewModel = viewModel, mainViewModel = workspaceViewModel, scrollState = scrollState)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        window.addOnFrameMetricsAvailableListener(frameMetricsListener, frameMetricsHandler)
    }

    override fun onPause() {
        window.removeOnFrameMetricsAvailableListener(frameMetricsListener)
        super.onPause()
    }

    private fun startAlphaPulseService() {
        try {
            // The composition attaches the selected coin once it is known; this boot
            // call only brings the foreground service up with the last persisted choice.
            AlphaPulseService.start(
                applicationContext,
                WorkspaceSelectionStore.shared.selectedSymbol.value.orEmpty()
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}

