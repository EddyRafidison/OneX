package com.onex.app;

import android.Manifest;
import android.content.Intent;
import android.content.ActivityNotFoundException;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.Surface;
import android.widget.ImageButton;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.core.app.ActivityCompat;

import com.google.android.material.snackbar.Snackbar;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;
import com.google.common.util.concurrent.ListenableFuture;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/** CameraX and ML Kit QR scanner. Image selection uses the Android Storage Access Framework. */
public final class QrScannerActivity extends AppCompatActivity {
    public static final String EXTRA_QR_VALUE = "com.onex.app.qr_value";

    private PreviewView previewView;
    private android.view.View root;
    private TextView instructionText;
    private ProcessCameraProvider cameraProvider;
    private ImageAnalysis imageAnalysis;
    private final ExecutorService cameraExecutor = Executors.newSingleThreadExecutor();
    private final AtomicBoolean processingFrame = new AtomicBoolean(false);
    private final AtomicBoolean processingFile = new AtomicBoolean(false);
    private final AtomicBoolean resultDelivered = new AtomicBoolean(false);
    private final AtomicBoolean cameraStartInProgress = new AtomicBoolean(false);
    private boolean cameraBound;
    private boolean awaitingPermissionSettingsReturn;
    private BarcodeScanner barcodeScanner;
    private ActivityResultLauncher<String> cameraPermissionLauncher;
    private ActivityResultLauncher<String[]> openDocumentLauncher;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_qr_scanner);
        root = findViewById(R.id.qrScannerRoot);
        previewView = findViewById(R.id.qrScannerPreview);
        instructionText = findViewById(R.id.tvQrScannerInstruction);
        ImageButton close = findViewById(R.id.btnQrScannerClose);
        ImageButton openFile = findViewById(R.id.btnQrScannerOpenFile);
        close.setOnClickListener(view -> finish());
        openFile.setOnClickListener(view -> openDocumentLauncher.launch(new String[]{"image/*"}));

        BarcodeScannerOptions options = new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build();
        barcodeScanner = BarcodeScanning.getClient(options);

        cameraPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) startCamera();
                    else showCameraPermissionMessage();
                });
        openDocumentLauncher = registerForActivityResult(
                new ActivityResultContracts.OpenDocument(), this::scanSelectedImage);

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            requestCameraPermission();
        }
    }

    private static final String PERMISSION_PREFERENCES = "onex_runtime_permissions";
    private static final String KEY_CAMERA_PERMISSION_REQUESTED = "camera_requested";

    private void requestCameraPermission() {
        boolean requestedBefore = getSharedPreferences(PERMISSION_PREFERENCES, MODE_PRIVATE)
                .getBoolean(KEY_CAMERA_PERMISSION_REQUESTED, false);
        if (ActivityCompat.shouldShowRequestPermissionRationale(this, Manifest.permission.CAMERA)) {
            Snackbar.make(root, R.string.qr_scan_camera_rationale, Snackbar.LENGTH_INDEFINITE)
                    .setAction(R.string.permission_continue, view -> launchCameraPermissionRequest())
                    .show();
        } else if (requestedBefore) {
            Snackbar.make(root, R.string.qr_scan_camera_settings, Snackbar.LENGTH_INDEFINITE)
                    .setAction(R.string.permission_open_settings, view -> openAppPermissionSettings())
                    .show();
        } else {
            launchCameraPermissionRequest();
        }
    }

    private void launchCameraPermissionRequest() {
        getSharedPreferences(PERMISSION_PREFERENCES, MODE_PRIVATE).edit()
                .putBoolean(KEY_CAMERA_PERMISSION_REQUESTED, true).apply();
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
    }

    private void openAppPermissionSettings() {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null));
        try {
            awaitingPermissionSettingsReturn = true;
            startActivity(intent);
        } catch (ActivityNotFoundException unavailable) {
            awaitingPermissionSettingsReturn = false;
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Opening Android camera permission settings", unavailable);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (awaitingPermissionSettingsReturn) {
            awaitingPermissionSettingsReturn = false;
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED) {
                startCamera();
            } else {
                requestCameraPermission();
            }
            return;
        }
        if (!resultDelivered.get() && !processingFile.get()
                && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        }
    }

    private void showCameraPermissionMessage() {
        if (isFinishing() || isDestroyed()) return;
        Snackbar.make(root, R.string.qr_scan_camera_permission, Snackbar.LENGTH_INDEFINITE)
                .setAction(R.string.permission_try_again, view -> requestCameraPermission())
                .show();
    }

    private void startCamera() {
        if (isFinishing() || isDestroyed() || cameraBound
                || !cameraStartInProgress.compareAndSet(false, true)) return;
        ListenableFuture<ProcessCameraProvider> providerFuture;
        try {
            providerFuture = ProcessCameraProvider.getInstance(this);
        } catch (RuntimeException unavailable) {
            cameraStartInProgress.set(false);
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Starting the QR camera", unavailable);
            return;
        }
        providerFuture.addListener(() -> {
            try {
                if (isFinishing() || isDestroyed()
                        || ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                        != PackageManager.PERMISSION_GRANTED) return;
                cameraProvider = providerFuture.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());

                int rotation = previewView.getDisplay() == null
                        ? Surface.ROTATION_0 : previewView.getDisplay().getRotation();
                imageAnalysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setTargetRotation(rotation)
                        .build();
                imageAnalysis.setAnalyzer(cameraExecutor, this::analyzeFrame);

                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA,
                        preview, imageAnalysis);
                cameraBound = true;
            } catch (Exception exception) {
                cameraBound = false;
                FailureLogManager.recordJavaException(getApplicationContext(),
                        "Binding the QR camera", exception);
            } finally {
                cameraStartInProgress.set(false);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @androidx.annotation.OptIn(markerClass = androidx.camera.core.ExperimentalGetImage.class)
    private void analyzeFrame(@NonNull ImageProxy imageProxy) {
        if (resultDelivered.get() || !processingFrame.compareAndSet(false, true)) {
            imageProxy.close();
            return;
        }
        android.media.Image mediaImage = imageProxy.getImage();
        if (mediaImage == null) {
            processingFrame.set(false);
            imageProxy.close();
            return;
        }
        final java.util.concurrent.atomic.AtomicReference<String> foundValue =
                new java.util.concurrent.atomic.AtomicReference<>(null);
        try {
            InputImage inputImage = InputImage.fromMediaImage(
                    mediaImage, imageProxy.getImageInfo().getRotationDegrees());
            barcodeScanner.process(inputImage)
                    .addOnSuccessListener(barcodes -> foundValue.set(firstQrValue(barcodes)))
                    .addOnCompleteListener(task -> {
                        imageProxy.close();
                        processingFrame.set(false);
                        String raw = foundValue.get();
                        if (raw != null && !resultDelivered.get()) {
                            runOnUiThread(() -> deliverQrValue(raw));
                        }
                    });
        } catch (RuntimeException exception) {
            processingFrame.set(false);
            imageProxy.close();
            FailureLogManager.recordJavaException(getApplicationContext(),
                    "Analyzing a QR camera frame", exception);
        }
    }

    private void scanSelectedImage(@Nullable Uri uri) {
        if (uri == null || resultDelivered.get() || !processingFile.compareAndSet(false, true)) return;
        if (cameraProvider != null) cameraProvider.unbindAll();
        cameraBound = false;
        instructionText.setText(R.string.qr_scan_processing);
        cameraExecutor.execute(() -> {
            try {
                InputImage inputImage = InputImage.fromFilePath(getApplicationContext(), uri);
                barcodeScanner.process(inputImage)
                        .addOnSuccessListener(barcodes -> {
                            String raw = firstQrValue(barcodes);
                            if (raw != null) runOnUiThread(() -> deliverQrValue(raw));
                            else runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    instructionText.setText(R.string.qr_scan_instruction);
                                    Snackbar.make(root, R.string.qr_scan_not_found, Snackbar.LENGTH_LONG).show();
                                    restartCameraIfAllowed();
                                }
                            });
                        })
                        .addOnFailureListener(exception -> {
                            FailureLogManager.recordJavaException(getApplicationContext(),
                                    "Decoding a QR code from an image", exception);
                            runOnUiThread(() -> {
                                if (!isFinishing() && !isDestroyed()) {
                                    instructionText.setText(R.string.qr_scan_instruction);
                                    restartCameraIfAllowed();
                                }
                            });
                        })
                        .addOnCompleteListener(task -> processingFile.set(false));
            } catch (IOException | RuntimeException exception) {
                processingFile.set(false);
                FailureLogManager.recordJavaException(getApplicationContext(),
                        "Reading the selected QR image", exception);
                runOnUiThread(() -> {
                    if (!isFinishing() && !isDestroyed()) {
                        instructionText.setText(R.string.qr_scan_instruction);
                        restartCameraIfAllowed();
                    }
                });
            }
        });
    }

    private void restartCameraIfAllowed() {
        if (!isFinishing() && !isDestroyed()
                && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        }
    }

    @Nullable
    private String firstQrValue(List<Barcode> barcodes) {
        if (barcodes == null) return null;
        for (Barcode barcode : barcodes) {
            if (barcode != null && barcode.getFormat() == Barcode.FORMAT_QR_CODE) {
                String raw = barcode.getRawValue();
                if (raw != null && !raw.trim().isEmpty()) return raw.trim();
            }
        }
        return null;
    }

    private void deliverQrValue(@NonNull String rawValue) {
        if (isFinishing() || isDestroyed() || !resultDelivered.compareAndSet(false, true)) return;
        if (cameraProvider != null) cameraProvider.unbindAll();
        cameraBound = false;
        Intent result = new Intent();
        result.putExtra(EXTRA_QR_VALUE, rawValue);
        setResult(RESULT_OK, result);
        finish();
    }

    @Override
    protected void onDestroy() {
        if (imageAnalysis != null) imageAnalysis.clearAnalyzer();
        if (cameraProvider != null) cameraProvider.unbindAll();
        cameraBound = false;
        if (barcodeScanner != null) barcodeScanner.close();
        cameraExecutor.shutdown();
        super.onDestroy();
    }
}
