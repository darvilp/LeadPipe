package org.schabi.newpipe

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.databinding.ActivityLeadpipeUpdateBinding
import org.schabi.newpipe.util.DeviceUtils
import org.schabi.newpipe.util.ThemeHelper
import org.schabi.newpipe.views.FocusOverlayView
import java.io.File

internal sealed interface UpdateState {
    object Checking : UpdateState
    object Current : UpdateState
    data class Available(val release: LeadPipeRelease) : UpdateState
    data class Downloading(val version: String, val percent: Int = 0) : UpdateState
    data class Ready(val version: String, val file: File) : UpdateState
    data class Failed(val message: Int) : UpdateState
}

internal class UpdateModel(app: Application) : AndroidViewModel(app) {
    val state = MutableLiveData<UpdateState>()
    var openInstaller = false

    init {
        checkLatest()
    }

    fun checkLatest() = run(UpdateState.Checking, R.string.leadpipe_update_failed) {
        val release = LeadPipeUpdate.latest()
        val newer = requireNotNull(release.compareToInstalled(BuildConfig.VERSION_NAME)) > 0
        when {
            !newer -> UpdateState.Current
            release.downloadUrl == null -> UpdateState.Failed(R.string.leadpipe_incompatible)
            else -> UpdateState.Available(release)
        }
    }

    fun download(release: LeadPipeRelease) = run(
        UpdateState.Downloading(release.version), R.string.leadpipe_download_failed
    ) {
        val job = kotlin.coroutines.coroutineContext
        val file = LeadPipeUpdate.download(getApplication(), release, { job.ensureActive() }) {
            state.postValue(UpdateState.Downloading(release.version, it))
        }
        if (file == null) UpdateState.Failed(R.string.leadpipe_invalid_package)
        else UpdateState.Ready(release.version, file)
    }

    private fun run(initial: UpdateState, failure: Int, block: suspend () -> UpdateState) {
        state.value = initial
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { block() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                UpdateState.Failed(failure)
            }
            openInstaller = result is UpdateState.Ready
            state.value = result
        }
    }
}

/** User-initiated only. Startup checks still just post an update notification. */
class LeadPipeUpdateActivity : AppCompatActivity() {
    private lateinit var views: ActivityLeadpipeUpdateBinding
    private lateinit var model: UpdateModel
    private val access = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val ready = model.state.value as? UpdateState.Ready ?: return@registerForActivityResult
        model.openInstaller = canInstall()
        render(ready)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(ThemeHelper.getSettingsThemeStyle(this))
        super.onCreate(savedInstanceState)
        views = ActivityLeadpipeUpdateBinding.inflate(layoutInflater)
        setContentView(views.root)
        if (DeviceUtils.isTv(this)) FocusOverlayView.setupFocusObserver(this)
        views.installed.text = getString(R.string.leadpipe_installed, BuildConfig.VERSION_NAME)
        views.close.setOnClickListener { finish() }
        model = ViewModelProvider(this)[UpdateModel::class.java]
        model.state.observe(this, ::render)
    }

    override fun onPostResume() {
        super.onPostResume()
        views.root.post {
            if (!isFinishing && lifecycle.currentState == Lifecycle.State.RESUMED) {
                (model.state.value as? UpdateState.Ready)?.let(::render)
            }
        }
    }

    private fun render(state: UpdateState) {
        val busy = state is UpdateState.Downloading || state is UpdateState.Checking
        views.progress.isVisible = busy
        views.close.setText(if (busy) R.string.cancel else R.string.close)
        views.action.isVisible = !busy && state != UpdateState.Current
        views.releases.isVisible = state is UpdateState.Failed || state is UpdateState.Available
        views.releases.setOnClickListener {
            val url = (state as? UpdateState.Available)?.release?.releaseUrl ?: LeadPipeRelease.RELEASES_URL
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(this, R.string.leadpipe_browser_unavailable, Toast.LENGTH_LONG).show()
            }
        }
        when (state) {
            UpdateState.Checking -> {
                views.status.setText(R.string.checking_updates_toast)
                views.progress.isIndeterminate = true
            }
            UpdateState.Current -> views.status.setText(R.string.leadpipe_update_current)
            is UpdateState.Failed -> {
                views.status.setText(state.message)
                action(R.string.retry) { model.checkLatest() }
            }
            is UpdateState.Available -> {
                views.status.text = getString(R.string.leadpipe_new_version, state.release.version)
                action(R.string.leadpipe_download_install) { model.download(state.release) }
            }
            is UpdateState.Downloading -> {
                views.progress.isIndeterminate = state.percent == 0 || state.percent == 100
                views.progress.progress = state.percent
                views.status.text = if (state.percent == 100) getString(R.string.leadpipe_check_package)
                    else getString(R.string.leadpipe_downloading, state.version)
            }
            is UpdateState.Ready -> {
                if (!canInstall()) {
                    views.status.setText(R.string.leadpipe_install_access)
                    action(R.string.leadpipe_allow_updates) {
                        try {
                            access.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                "package:$packageName".toUri()))
                        } catch (_: RuntimeException) {
                            installationFailed()
                        }
                    }
                } else {
                    views.status.text = getString(R.string.leadpipe_install_ready, state.version)
                    action(R.string.install) { install(state.file) }
                    if (model.openInstaller && lifecycle.currentState == Lifecycle.State.RESUMED) {
                        install(state.file)
                    }
                }
            }
        }
    }

    private fun action(label: Int, onClick: () -> Unit) {
        views.action.setText(label)
        views.action.setOnClickListener { onClick() }
        if (DeviceUtils.isTv(this)) views.action.requestFocus()
    }

    private fun canInstall() = Build.VERSION.SDK_INT < 26 || packageManager.canRequestPackageInstalls()

    private fun install(file: File) {
        model.openInstaller = false
        if (!file.isFile) {
            model.checkLatest()
            return
        }
        try {
            startActivity(LeadPipeUpdate.installer(this, file))
        } catch (_: RuntimeException) {
            installationFailed()
        }
    }

    private fun installationFailed() {
        model.openInstaller = false
        model.state.value = UpdateState.Failed(R.string.leadpipe_install_failed)
    }
}
