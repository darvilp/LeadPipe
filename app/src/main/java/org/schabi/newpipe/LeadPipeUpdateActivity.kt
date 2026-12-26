package org.schabi.newpipe

import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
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
    data class Current(val message: Int) : UpdateState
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
        val app = getApplication<Application>()
        val release = LeadPipeChannels.latest(app)
        val comparison = requireNotNull(release.compareToInstalled(BuildConfig.VERSION_NAME))
        when {
            comparison < 0 && !LeadPipeChannels.experimental(app) -> UpdateState.Current(R.string.lp_wait_stable)
            comparison <= 0 -> UpdateState.Current(R.string.leadpipe_update_current)
            !release.supportsDatabase(LeadPipeChannels.DATABASE) -> UpdateState.Current(R.string.lp_wait_database)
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
        views.installed.text = getString(R.string.lp_channel_installed, getString(channelName(this)), BuildConfig.VERSION_NAME)
        val busy = state is UpdateState.Downloading || state is UpdateState.Checking
        views.progress.isVisible = busy
        views.close.setText(if (busy) R.string.cancel else R.string.close)
        views.action.isVisible = !busy && state !is UpdateState.Current
        val available = (state as? UpdateState.Available)?.release
        views.remind.isVisible = available != null && LeadPipeChannels.enabled(this)
        views.skip.isVisible = views.remind.isVisible
        val notes = available?.notes.orEmpty()
        views.releases.isVisible = notes.isNotBlank() || state is UpdateState.Failed
        views.releases.setText(if (notes.isNotBlank()) R.string.leadpipe_view_release_notes else R.string.leadpipe_releases_title)
        views.releases.setOnClickListener {
            if (notes.isNotBlank()) {
                AlertDialog.Builder(this)
                    .setTitle(R.string.leadpipe_view_release_notes)
                    .setMessage(notes.replace(Regex("""\[([^]]+)]\([^)]+\)"""), "$1")
                        .replace("**", "").replace(Regex("""(?m)^#+ """), ""))
                    .setPositiveButton(R.string.close, null)
                    .show()
            } else try {
                startActivity(Intent(Intent.ACTION_VIEW, LeadPipeRelease.RELEASES_URL.toUri()))
            } catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(this, R.string.leadpipe_browser_unavailable, Toast.LENGTH_LONG).show()
            }
        }
        when (state) {
            UpdateState.Checking -> {
                views.status.setText(R.string.checking_updates_toast)
                views.progress.isIndeterminate = true
            }
            is UpdateState.Current -> views.status.setText(state.message)
            is UpdateState.Failed -> {
                views.status.setText(state.message)
                action(R.string.retry) { model.checkLatest() }
            }
            is UpdateState.Available -> {
                val version = state.release.version
                val type = if (state.release.experimental) R.string.lp_experimental else R.string.lp_stable
                views.status.text = getString(R.string.leadpipe_new_version, "$version (${getString(type)})")
                views.remind.setOnClickListener { dismissUpdate(version, false) }
                views.skip.setOnClickListener { dismissUpdate(version, true) }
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

    private fun dismissUpdate(version: String, skip: Boolean) {
        LeadPipeChannels.dismiss(this, version, skip)
        val message = if (skip) getString(R.string.lp_notice_skipped, version) else getString(R.string.lp_notice_later)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        finish()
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
