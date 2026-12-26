package org.schabi.newpipe

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit

class UpdateFileProvider : FileProvider()

/** Only the ABI-specific stable release selected by LeadPipeRelease may reach the installer. */
internal object LeadPipeUpdate {
    private const val MAX_BYTES = 256L * 1024 * 1024
    private val client by lazy {
        // Keep app cookies and service-specific request headers out of the release download.
        OkHttpClient.Builder().followSslRedirects(false).readTimeout(45, TimeUnit.SECONDS).build()
    }

    fun latest(): LeadPipeRelease {
        val body = NewVersionWorker.latestReleaseResponse().responseBody()
        return LeadPipeRelease.fromJson(body, Build.SUPPORTED_ABIS)
            ?: throw IOException("Invalid release")
    }

    fun download(
        context: Context,
        release: LeadPipeRelease,
        checkActive: () -> Unit,
        progress: (Int) -> Unit
    ): File? {
        val url = requireNotNull(release.downloadUrl)
        require(release.compareToInstalled(BuildConfig.VERSION_NAME)?.let { it > 0 } == true)
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val file = File(directory, "LeadPipe-${release.version}.apk")
        // Bound storage to the current version, including abandoned partial downloads.
        directory.listFiles()?.forEach { previous ->
            if (previous != file && previous.extension == "apk" &&
                (previous.name.startsWith("LeadPipe-") || previous.lastModified() <
                    System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1))) {
                previous.delete()
            }
        }
        // Verify the cached file again after a settings change or installer cancellation.
        if (file.exists() && verify(context, file, release.version)) return file
        val partial = File.createTempFile("update-", ".apk", directory)
        try {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (response.code != 200) throw IOException("Download failed")
                partial.outputStream().buffered().use { output ->
                    copyApk(response.body.byteStream(), response.body.contentLength(), output,
                        checkActive, progress)
                }
            }
            checkActive()
            progress(100)
            if (!verify(context, partial, release.version)) return null
            if (!partial.renameTo(file)) throw IOException("Could not save update")
            return file
        } finally {
            partial.delete()
        }
    }

    internal fun copyApk(
        input: InputStream, length: Long, output: OutputStream,
        checkActive: () -> Unit, progress: (Int) -> Unit
    ) {
        if (length > MAX_BYTES) throw IOException("Update too large")
        val buffer = ByteArray(64 * 1024)
        var count = 0L
        var percent = 0
        while (true) {
            checkActive()
            val read = input.read(buffer)
            if (read < 0) break
            count += read
            if (count > MAX_BYTES || (length >= 0 && count > length)) {
                throw IOException("Update too large")
            }
            output.write(buffer, 0, read)
            if (length > 0 && count * 100 / length > percent) {
                percent = (count * 100 / length).toInt()
                if (percent < 100) progress(percent)
            }
        }
        if (count == 0L || (length >= 0 && count != length)) throw IOException("Incomplete update")
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.signers() = if (Build.VERSION.SDK_INT >= 28) {
        signingInfo?.apkContentsSigners
    } else {
        signatures
    }

    // Android 9 can skip certificate collection without GET_SIGNATURES. Still compare
    // only the actual current signers on API 28+, never the signing history.
    @Suppress("DEPRECATION")
    private val signingFlags get() = when {
        Build.VERSION.SDK_INT == 28 -> PackageManager.GET_SIGNING_CERTIFICATES or
            PackageManager.GET_SIGNATURES
        Build.VERSION.SDK_INT > 28 -> PackageManager.GET_SIGNING_CERTIFICATES
        else -> PackageManager.GET_SIGNATURES
    }

    @Suppress("DEPRECATION")
    internal fun signedArchive(manager: PackageManager, file: File): PackageInfo? =
        manager.getPackageArchiveInfo(file.absolutePath, signingFlags)
            ?.takeUnless { it.signers().isNullOrEmpty() }

    @Suppress("DEPRECATION")
    fun verify(context: Context, file: File, expectedVersion: String): Boolean {
        val manager = context.packageManager
        val archive = signedArchive(manager, file) ?: return false
        val installed = manager.getPackageInfo(context.packageName, signingFlags)
        return matches(archive.packageName, installed.packageName, archive.versionName,
            expectedVersion, PackageInfoCompat.getLongVersionCode(archive),
            PackageInfoCompat.getLongVersionCode(installed),
            archive.signers()?.toSet(), installed.signers()?.toSet())
    }

    internal fun <T> matches(
        packageName: String, installedPackage: String, version: String?, expected: String,
        code: Long, installedCode: Long, signers: Set<T>?, installedSigners: Set<T>?
    ) = packageName == installedPackage && version == expected && code > installedCode &&
        !signers.isNullOrEmpty() && signers == installedSigners

    fun installer(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}
