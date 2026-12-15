package dev.slev.dshremote

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import dev.slev.dshremote.databinding.ActivityScanBinding
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Full-screen QR scanner used to read DSH login links. */
class ScanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityScanBinding
    private val decoder = QrDecoder()
    private val cameraExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val resultDelivered = AtomicBoolean(false)
    private val resetHintRunnable = Runnable { binding.hint.setText(R.string.scan_hint) }

    private var camera: Camera? = null
    private var cameraRequested = false
    private var cameraBound = false
    private var torchOn = false
    private var permissionRequestedOnce = false
    private var lastAnalyzeAt = 0L
    private var lastInvalidHintAt = 0L

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                showScannerUi()
                startCamera()
            } else {
                showPermissionView()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        binding = ActivityScanBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.controls) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            view.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }

        binding.closeButton.setOnClickListener { finish() }
        binding.torchButton.setOnClickListener { toggleTorch() }
        binding.permissionButton.setOnClickListener { onPermissionButtonClicked() }

        if (hasCameraPermission()) {
            showScannerUi()
            startCamera()
        } else {
            showPermissionView()
            requestCameraPermission()
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasCameraPermission()) {
            showScannerUi()
            startCamera()
            updateTorchUi()
        } else if (permissionRequestedOnce) {
            showPermissionView()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        cameraExecutor.shutdown()
        super.onDestroy()
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestCameraPermission() {
        permissionRequestedOnce = true
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun onPermissionButtonClicked() {
        if (!hasCameraPermission() &&
            (shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) || !permissionRequestedOnce)
        ) {
            requestCameraPermission()
        } else if (!hasCameraPermission()) {
            openAppSettings()
        } else {
            showScannerUi()
            startCamera()
        }
    }

    private fun openAppSettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null),
                ),
            )
        } catch (e: Exception) {
            Log.w(TAG, "Unable to open app settings", e)
            Toast.makeText(this, R.string.scan_camera_error, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showScannerUi() {
        binding.permissionView.visibility = View.GONE
        binding.overlay.visibility = View.VISIBLE
        binding.hint.visibility = View.VISIBLE
    }

    private fun showPermissionView() {
        binding.permissionView.visibility = View.VISIBLE
        binding.overlay.visibility = View.GONE
        binding.hint.visibility = View.GONE
        binding.torchButton.visibility = View.GONE
        val canAskAgain = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) || !permissionRequestedOnce
        binding.permissionButton.setText(
            if (canAskAgain) R.string.scan_request_permission else R.string.scan_open_settings,
        )
    }

    private fun startCamera() {
        if (cameraBound || cameraRequested) return
        cameraRequested = true
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener(
            {
                if (isFinishing || isDestroyed) return@addListener
                try {
                    val provider = future.get()
                    provider.unbindAll()

                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(binding.previewView.surfaceProvider)
                    }
                    val resolutionSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                            ),
                        )
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setResolutionSelector(resolutionSelector)
                        .build()
                    analysis.setAnalyzer(cameraExecutor) { image -> analyze(image) }

                    camera = provider.bindToLifecycle(
                        this,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    cameraBound = true
                    updateTorchUi()
                } catch (e: Exception) {
                    cameraRequested = false
                    cameraBound = false
                    Log.e(TAG, "Unable to start camera", e)
                    Toast.makeText(this, R.string.scan_camera_error, Toast.LENGTH_SHORT).show()
                }
            },
            ContextCompat.getMainExecutor(this),
        )
    }

    private fun toggleTorch() {
        val activeCamera = camera ?: return
        if (activeCamera.cameraInfo.hasFlashUnit().not()) return
        torchOn = !torchOn
        activeCamera.cameraControl.enableTorch(torchOn)
        updateTorchUi()
    }

    private fun updateTorchUi() {
        val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
        binding.torchButton.visibility = if (hasFlash) View.VISIBLE else View.GONE
        binding.torchButton.setImageResource(
            if (torchOn) R.drawable.ic_flash_on else R.drawable.ic_flash_off,
        )
    }

    private fun analyze(image: ImageProxy) {
        if (resultDelivered.get()) {
            image.close()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastAnalyzeAt < ANALYZE_INTERVAL_MS) {
            image.close()
            return
        }
        lastAnalyzeAt = now
        try {
            val text = decoder.decodeLuminance(yPlaneBytes(image), image.width, image.height)
            if (text == null) return
            if (UrlTools.isHttpUrl(text)) {
                if (resultDelivered.compareAndSet(false, true)) {
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        binding.previewView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                        setResult(RESULT_OK, Intent().putExtra(EXTRA_RESULT, text))
                        finish()
                    }
                }
            } else if (now - lastInvalidHintAt > INVALID_HINT_INTERVAL_MS) {
                lastInvalidHintAt = now
                runOnUiThread { showInvalidQrHint() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "QR decode failed", e)
        } finally {
            image.close()
        }
    }

    private fun yPlaneBytes(image: ImageProxy): ByteArray {
        val plane = image.planes[0]
        val width = image.width
        val height = image.height
        val rowStride = plane.rowStride
        val source = plane.buffer.duplicate()
        val data = ByteArray(width * height)
        var offset = 0
        for (row in 0 until height) {
            val start = row * rowStride
            if (start + width > source.limit()) break
            source.position(start)
            source.get(data, offset, width)
            offset += width
        }
        return data
    }

    private fun showInvalidQrHint() {
        if (isFinishing || isDestroyed) return
        binding.hint.setText(R.string.scan_invalid_qr)
        mainHandler.removeCallbacks(resetHintRunnable)
        mainHandler.postDelayed(resetHintRunnable, INVALID_HINT_INTERVAL_MS)
    }

    companion object {
        const val EXTRA_RESULT = "dev.slev.dshremote.SCAN_RESULT"
        private const val TAG = "ScanActivity"
        private const val ANALYZE_INTERVAL_MS = 80L
        private const val INVALID_HINT_INTERVAL_MS = 1_500L
    }
}
