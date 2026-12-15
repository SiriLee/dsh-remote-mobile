package dev.slev.dshremote

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Bridges WebView file inputs to native sources: camera capture, the system
 * photo picker, and the Storage Access Framework document picker.
 */
class AttachmentPicker(private val activity: AppCompatActivity) {

    private data class PendingRequest(
        val tabId: Long,
        val callback: ValueCallback<Array<Uri>>,
        val acceptTypes: List<String>,
        val allowMultiple: Boolean,
    )

    private var pending: PendingRequest? = null
    private var pendingCameraUri: Uri? = null
    private var pendingActionAfterPermission: (() -> Unit)? = null

    private val takePictureLauncher =
        activity.registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val uri = pendingCameraUri
            pendingCameraUri = null
            if (success && uri != null) deliver(listOf(uri)) else cancelCurrent()
        }

    private val pickPhotoSingleLauncher =
        activity.registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            deliver(uri?.let(::listOf))
        }

    private val pickPhotoMultipleLauncher =
        activity.registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris ->
            deliver(uris)
        }

    private val pickFileSingleLauncher =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            deliver(uri?.let(::listOf))
        }

    private val pickFileMultipleLauncher =
        activity.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            deliver(uris)
        }

    private val cameraPermissionLauncher =
        activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = pendingActionAfterPermission
            pendingActionAfterPermission = null
            if (granted) {
                action?.invoke()
            } else {
                Toast.makeText(activity, R.string.toast_camera_permission_denied, Toast.LENGTH_SHORT).show()
                cancelCurrent()
            }
        }

    fun open(tabId: Long, callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams) {
        cancelCurrent()
        val acceptTypes = params.acceptTypes
            .flatMap { it.split(',') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val allowMultiple = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        pending = PendingRequest(tabId, callback, acceptTypes, allowMultiple)

        val imagesAllowed = acceptsImages(acceptTypes)
        val items = buildList {
            if (imagesAllowed) {
                add(
                    ActionSheetDialog.ActionItem(
                        iconRes = R.drawable.ic_camera,
                        label = activity.getString(R.string.attachment_camera),
                        onClick = { launchCamera() },
                    ),
                )
                add(
                    ActionSheetDialog.ActionItem(
                        iconRes = R.drawable.ic_image,
                        label = activity.getString(R.string.attachment_gallery),
                        onClick = { launchGallery() },
                    ),
                )
            }
            add(
                ActionSheetDialog.ActionItem(
                    iconRes = R.drawable.ic_folder,
                    label = activity.getString(R.string.attachment_files),
                    onClick = { launchFiles() },
                ),
            )
        }
        ActionSheetDialog(
            activity = activity,
            title = activity.getString(R.string.attachment_sheet_title),
            items = items,
            onDismiss = { cancelCurrent() },
        ).show()
    }

    fun cancelForTab(tabId: Long) {
        if (pending?.tabId == tabId) {
            pendingActionAfterPermission = null
            cancelCurrent()
        }
    }

    fun cancelAll() {
        pendingActionAfterPermission = null
        pendingCameraUri = null
        cancelCurrent()
    }

    private fun launchCamera() {
        if (pending == null) return
        if (hasCameraPermission()) {
            launchCameraInternal()
        } else {
            pendingActionAfterPermission = { launchCameraInternal() }
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCameraInternal() {
        if (pending == null) return
        try {
            val directory = File(activity.cacheDir, "attachments").apply { mkdirs() }
            cleanupOldCaptures(directory)
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(directory, "IMG_$stamp.jpg")
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No camera app available", e)
            failPicker(activity.getString(R.string.toast_picker_unavailable))
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start camera capture", e)
            failPicker(activity.getString(R.string.toast_picker_unavailable))
        }
    }

    private fun launchGallery() {
        if (pending == null) return
        try {
            val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            if (pending?.allowMultiple == true) {
                pickPhotoMultipleLauncher.launch(request)
            } else {
                pickPhotoSingleLauncher.launch(request)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start photo picker", e)
            failPicker(activity.getString(R.string.toast_picker_unavailable))
        }
    }

    private fun launchFiles() {
        val request = pending ?: return
        try {
            val mimeTypes = toMimeTypes(request.acceptTypes)
            if (request.allowMultiple) {
                pickFileMultipleLauncher.launch(mimeTypes)
            } else {
                pickFileSingleLauncher.launch(mimeTypes)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to start document picker", e)
            failPicker(activity.getString(R.string.toast_picker_unavailable))
        }
    }

    private fun failPicker(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        cancelCurrent()
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun deliver(uris: List<Uri>?) {
        val request = pending ?: return
        pending = null
        pendingActionAfterPermission = null
        val result = uris?.takeIf { it.isNotEmpty() }?.toTypedArray()
        request.callback.onReceiveValue(result)
    }

    private fun cancelCurrent() {
        val request = pending ?: return
        pending = null
        pendingActionAfterPermission = null
        request.callback.onReceiveValue(null)
    }

    private fun acceptsImages(acceptTypes: List<String>): Boolean {
        if (acceptTypes.isEmpty()) return true
        return acceptTypes.any { raw ->
            val value = raw.trim().lowercase(Locale.US)
            value.startsWith("image/") ||
                (value.startsWith(".") &&
                    MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(value.removePrefix("."))
                        ?.startsWith("image/") == true)
        }
    }

    private fun toMimeTypes(acceptTypes: List<String>): Array<String> {
        val types = acceptTypes.mapNotNull { raw ->
            val value = raw.trim().lowercase(Locale.US)
            when {
                value.isEmpty() -> null
                value.startsWith(".") ->
                    MimeTypeMap.getSingleton().getMimeTypeFromExtension(value.removePrefix("."))
                value.contains("/") -> value
                else -> null
            }
        }.distinct()
        return (if (types.isEmpty()) listOf("*/*") else types).toTypedArray()
    }

    private fun cleanupOldCaptures(directory: File) {
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1)
        directory.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < cutoff) {
                file.delete()
            }
        }
    }

    companion object {
        private const val TAG = "AttachmentPicker"
    }
}
