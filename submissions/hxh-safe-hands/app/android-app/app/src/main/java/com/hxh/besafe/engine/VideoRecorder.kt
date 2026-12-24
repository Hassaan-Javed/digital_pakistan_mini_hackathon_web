package com.hxh.besafe.engine

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.view.Surface
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.hxh.besafe.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class SavedRecording(
    val file: File,
    val incidentFolder: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
)

class VideoRecorder(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onStatusChanged: (Boolean, String) -> Unit,
) {
    private var cameraProvider: ProcessCameraProvider? = null
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var rotationJob: Job? = null
    private var dummyTexture: SurfaceTexture? = null
    private var dummySurface: Surface? = null

    private var currentIncidentId: String = ""
    private var segmentNumber: Int = 0
    private var keepRecording: Boolean = false
    private var copyToGallery: Boolean = false

    fun start(
        lifecycleOwner: LifecycleOwner,
        incidentId: String,
        saveCopyToGallery: Boolean,
    ) {
        if (keepRecording && currentIncidentId == incidentId) return
        if (!Permissions.hasCamera(context)) {
            onStatusChanged(false, "Camera permission missing")
            return
        }
        if (!hasEnoughFreeSpace()) {
            onStatusChanged(false, "Low storage (<200 MB)")
            return
        }
        currentIncidentId = incidentId
        copyToGallery = saveCopyToGallery
        segmentNumber = 0
        keepRecording = true

        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            runCatching {
                val provider = future.get()
                cameraProvider = provider
                val qualitySelector = QualitySelector.from(
                    Quality.HD,
                    FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                )
                val recorder = Recorder.Builder()
                    .setQualitySelector(qualitySelector)
                    .build()
                val capture = VideoCapture.withOutput(recorder)
                videoCapture = capture

                provider.unbindAll()
                try {
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, capture)
                } catch (_: Throwable) {
                    // Fallback: some OEM HALs require a Preview surface to bind VideoCapture.
                    val texture = SurfaceTexture(0).also { it.setDefaultBufferSize(640, 480) }
                    val surface = Surface(texture)
                    dummyTexture = texture
                    dummySurface = surface
                    val preview = Preview.Builder().build().also { p ->
                        p.setSurfaceProvider { req ->
                            req.provideSurface(surface, ContextCompat.getMainExecutor(context)) {}
                        }
                    }
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                }
                if (keepRecording) startNextSegment()
            }.onFailure {
                keepRecording = false
                onStatusChanged(false, "Camera unavailable on locked screen")
            }
        }, ContextCompat.getMainExecutor(context))
    }

    @SuppressLint("MissingPermission")
    private fun startNextSegment() {
        val capture = videoCapture ?: return
        if (!keepRecording || !hasEnoughFreeSpace()) {
            stop()
            return
        }
        segmentNumber += 1
        val dir = File(recordingsRootDir(context), currentIncidentId.ifBlank { "local" }).apply { mkdirs() }
        val file = File(dir, String.format(Locale.US, "clip_%03d.mp4", segmentNumber))
        val outputOptions = FileOutputOptions.Builder(file).build()

        val pending = capture.output.prepareRecording(context, outputOptions).apply {
            if (Permissions.hasMicrophone(context)) {
                withAudioEnabled()
            }
        }

        activeRecording = pending.start(ContextCompat.getMainExecutor(context)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    onStatusChanged(true, "Recording clip $segmentNumber (saved on phone)")
                    scheduleRotation()
                }
                is VideoRecordEvent.Finalize -> {
                    rotationJob?.cancel()
                    val hasUsableFile = file.exists() && file.length() > 0L
                    if (event.hasError()) {
                        android.util.Log.w("VideoRecorder", "Finalize error code=${event.error}, fileSize=${file.length()}")
                    }
                    if (hasUsableFile && copyToGallery) {
                        scope.launch(Dispatchers.IO) { copyFileToGallery(file, currentIncidentId) }
                    }
                    if (keepRecording) {
                        scope.launch(Dispatchers.Main) {
                            delay(250)
                            if (keepRecording) startNextSegment()
                        }
                    } else {
                        activeRecording = null
                        releaseCamera()
                        onStatusChanged(
                            false,
                            if (copyToGallery && hasUsableFile) {
                                "Saved locally & copied to Gallery ($segmentNumber clips)"
                            } else {
                                "Saved locally ($segmentNumber clips)"
                            }
                        )
                    }
                }
            }
        }
    }

    private fun scheduleRotation() {
        rotationJob?.cancel()
        rotationJob = scope.launch(Dispatchers.Main) {
            delay(SEGMENT_DURATION_MS)
            if (keepRecording) {
                activeRecording?.stop()
            }
        }
    }

    fun stop() {
        keepRecording = false
        rotationJob?.cancel()
        rotationJob = null
        val rec = activeRecording
        if (rec != null) {
            // Defer camera unbind until VideoRecordEvent.Finalize so the clip is not aborted.
            rec.stop()
        } else {
            releaseCamera()
            onStatusChanged(false, "Off")
        }
    }

    private fun releaseCamera() {
        runCatching { cameraProvider?.unbindAll() }
        cameraProvider = null
        videoCapture = null
        dummySurface?.release()
        dummySurface = null
        dummyTexture?.release()
        dummyTexture = null
    }

    private fun hasEnoughFreeSpace(): Boolean {
        val dir = recordingsRootDir(context).apply { mkdirs() }
        val stat = StatFs(dir.absolutePath)
        val availBytes = stat.availableBlocksLong * stat.blockSizeLong
        return availBytes >= MIN_FREE_BYTES
    }

    private fun copyFileToGallery(file: File, incidentId: String) {
        val tag = incidentId.take(8).ifBlank { System.currentTimeMillis().toString() }
        val displayName = "SafeHands_${tag}_${file.name}"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/SafeHands")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
        }
        val uri = runCatching {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        }.onFailure {
            android.util.Log.e("VideoRecorder", "MediaStore insert failed", it)
        }.getOrNull() ?: return

        runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: error("Null output stream for $uri")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            android.util.Log.i("VideoRecorder", "Copied $displayName to Gallery")
        }.onFailure {
            android.util.Log.e("VideoRecorder", "Failed copying $displayName to Gallery", it)
            runCatching { resolver.delete(uri, null, null) }
        }
    }

    companion object {
        private const val SEGMENT_DURATION_MS = 60_000L
        private const val MIN_FREE_BYTES = 200L * 1024L * 1024L

        fun recordingsRootDir(context: Context): File =
            File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "SafeHands")

        fun listSavedRecordings(context: Context): List<SavedRecording> {
            val root = recordingsRootDir(context)
            if (!root.exists()) return emptyList()
            return root.walkTopDown()
                .filter { it.isFile && it.extension.equals("mp4", ignoreCase = true) }
                .map {
                    SavedRecording(
                        file = it,
                        incidentFolder = it.parentFile?.name ?: "SafeHands",
                        sizeBytes = it.length(),
                        lastModifiedMs = it.lastModified(),
                    )
                }
                .sortedByDescending { it.lastModifiedMs }
                .toList()
        }
    }
}
