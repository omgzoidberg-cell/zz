package com.diga.gecko;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ExperimentalGetImage;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.common.InputImage;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 扫码页：CameraX 取景 + ML Kit 二维码识别（离线，参数与 z 的 QrScanner.kt
 * 一致：默认 BarcodeScanning client、只认 FORMAT_QR_CODE、KEEP_ONLY_LATEST），
 * 也可从相册选图识别。
 *
 * <p>调用方 startActivityForResult 启动；识别到二维码后
 * setResult(RESULT_OK, Intent 带 extra {@link #EXTRA_QR_TEXT}) 并 finish。
 * 返回键/取消按钮只关本页（RESULT_CANCELED）。
 *
 * <p>相机权限由调用方先申请为佳，本页也会兜底申请；无权限时仍可从相册选图。
 * manifest 需声明本 Activity 与 CAMERA 权限（见交付报告片段）。
 *
 * <p>纯 Activity + 自管 LifecycleRegistry，不依赖 AppCompat/ComponentActivity。
 */
public class QrScannerActivity extends Activity implements LifecycleOwner {

    public static final String EXTRA_QR_TEXT = "qr_text";

    private static final int REQUEST_CAMERA_PERMISSION = 1001;
    private static final int REQUEST_PICK_IMAGE = 1002;

    // Safari 淡蓝（与 z 一致的按钮配色）
    private static final int COLOR_BUTTON_BG = 0xFFDCEEFF;
    private static final int COLOR_BUTTON_TEXT = 0xFF0A6CFF;

    private final LifecycleRegistry lifecycleRegistry = new LifecycleRegistry(this);
    private final AtomicBoolean delivered = new AtomicBoolean(false);

    private PreviewView previewView;
    private TextView hintView;
    private TextView messageView;
    private Button galleryButton;

    private ProcessCameraProvider cameraProvider;
    private BarcodeScanner scanner;
    private ExecutorService analysisExecutor;
    private boolean cameraStarted;
    private boolean galleryBusy;

    @Override
    public Lifecycle getLifecycle() {
        return lifecycleRegistry;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE);
        scanner = BarcodeScanning.getClient();
        analysisExecutor = Executors.newSingleThreadExecutor();
        setContentView(buildContentView());

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
                == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            hintView.setText("需要相机权限才能扫码");
            requestPermissions(new String[]{Manifest.permission.CAMERA},
                    REQUEST_CAMERA_PERMISSION);
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START);
    }

    @Override
    protected void onResume() {
        super.onResume();
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME);
    }

    @Override
    protected void onPause() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE);
        super.onPause();
    }

    @Override
    protected void onStop() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY);
        if (cameraProvider != null) {
            try { cameraProvider.unbindAll(); } catch (Throwable ignored) {}
            cameraProvider = null;
        }
        if (scanner != null) {
            try { scanner.close(); } catch (Throwable ignored) {}
            scanner = null;
        }
        if (analysisExecutor != null) {
            analysisExecutor.shutdown();
            analysisExecutor = null;
        }
        super.onDestroy();
    }

    // ------------------------------------------------------------ 界面

    private View buildContentView() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.WHITE);

        previewView = new PreviewView(this);
        root.addView(previewView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        hintView = new TextView(this);
        hintView.setText("把二维码对准画面");
        hintView.setTextColor(Color.BLACK);
        hintView.setTextSize(16);
        hintView.setGravity(Gravity.CENTER);
        hintView.setBackgroundColor(0xCCFFFFFF);
        hintView.setPadding(dp(16), dp(10), dp(16), dp(10));
        FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP);
        root.addView(hintView, hintParams);

        messageView = new TextView(this);
        messageView.setTextColor(Color.WHITE);
        messageView.setTextSize(14);
        messageView.setGravity(Gravity.CENTER);
        GradientDrawable messageBg = new GradientDrawable();
        messageBg.setColor(0xA6000000);
        messageBg.setCornerRadius(dp(8));
        messageView.setBackground(messageBg);
        messageView.setPadding(dp(16), dp(8), dp(16), dp(8));
        messageView.setVisibility(View.GONE);
        FrameLayout.LayoutParams messageParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        messageParams.bottomMargin = dp(110);
        root.addView(messageView, messageParams);

        LinearLayout bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        bottomBar.setGravity(Gravity.CENTER);
        bottomBar.setBackgroundColor(Color.WHITE);
        bottomBar.setPadding(dp(16), dp(16), dp(16), dp(32));

        galleryButton = makeButton("从相册选择");
        galleryButton.setOnClickListener(v -> pickFromGallery());
        bottomBar.addView(galleryButton);

        Button cancelButton = makeButton("取消");
        cancelButton.setOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        cancelParams.leftMargin = dp(16);
        bottomBar.addView(cancelButton, cancelParams);

        root.addView(bottomBar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        return root;
    }

    private Button makeButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(COLOR_BUTTON_TEXT);
        button.setTextSize(15);
        button.setAllCaps(false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(COLOR_BUTTON_BG);
        bg.setCornerRadius(dp(10));
        button.setBackground(bg);
        button.setPadding(dp(24), dp(10), dp(24), dp(10));
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showMessage(String message) {
        runOnUiThread(() -> {
            messageView.setText(message);
            messageView.setVisibility(View.VISIBLE);
        });
    }

    // ------------------------------------------------------------ 相机

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_CAMERA_PERMISSION) return;
        if (grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            hintView.setText("把二维码对准画面");
            startCamera();
        } else {
            hintView.setText("需要相机权限才能扫码，可从相册选择图片");
        }
    }

    private void startCamera() {
        if (cameraStarted) return;
        cameraStarted = true;
        ListenableFuture<ProcessCameraProvider> future =
                ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                cameraProvider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(previewView.getSurfaceProvider());
                ImageAnalysis analysis = new ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build();
                analysis.setAnalyzer(analysisExecutor, this::analyzeFrame);
                cameraProvider.unbindAll();
                cameraProvider.bindToLifecycle(this,
                        CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
            } catch (Throwable t) {
                showMessage("相机打开失败，可从相册选择图片");
            }
        }, ContextCompat.getMainExecutor(this));
    }

    @ExperimentalGetImage
    private void analyzeFrame(ImageProxy imageProxy) {
        if (delivered.get() || scanner == null) {
            imageProxy.close();
            return;
        }
        android.media.Image mediaImage = imageProxy.getImage();
        if (mediaImage == null) {
            imageProxy.close();
            return;
        }
        InputImage image = InputImage.fromMediaImage(
                mediaImage, imageProxy.getImageInfo().getRotationDegrees());
        scanner.process(image)
                .addOnSuccessListener(barcodes -> {
                    String value = firstQrValue(barcodes);
                    if (value != null) deliver(value);
                })
                .addOnCompleteListener(task -> imageProxy.close());
    }

    // ------------------------------------------------------------ 相册

    private void pickFromGallery() {
        if (galleryBusy) return;
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(intent, REQUEST_PICK_IMAGE);
        } catch (Throwable t) {
            showMessage("打不开图片选择器");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQUEST_PICK_IMAGE || resultCode != RESULT_OK
                || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        galleryBusy = true;
        galleryButton.setEnabled(false);
        galleryButton.setText("识别中…");
        messageView.setVisibility(View.GONE);

        InputImage image;
        try {
            image = InputImage.fromFilePath(this, uri);
        } catch (Throwable t) {
            finishGallery("这张图片读取不了，换一张试试");
            return;
        }
        // 相册识别用独立 client，避免与相机帧共用时 close 时序互相影响。
        BarcodeScanner galleryScanner = BarcodeScanning.getClient();
        galleryScanner.process(image)
                .addOnSuccessListener(barcodes -> {
                    String value = firstQrValue(barcodes);
                    if (value == null) {
                        finishGallery("图片里没识别到二维码，换一张试试");
                    } else {
                        deliver(value);
                    }
                })
                .addOnFailureListener(e -> finishGallery("图片识别失败，换一张试试"))
                .addOnCompleteListener(task -> {
                    try { galleryScanner.close(); } catch (Throwable ignored) {}
                });
    }

    private void finishGallery(String message) {
        runOnUiThread(() -> {
            galleryBusy = false;
            galleryButton.setEnabled(true);
            galleryButton.setText("从相册选择");
            showMessage(message);
        });
    }

    // ------------------------------------------------------------ 结果

    private static String firstQrValue(List<Barcode> barcodes) {
        if (barcodes == null) return null;
        for (Barcode barcode : barcodes) {
            if (barcode.getFormat() == Barcode.FORMAT_QR_CODE) {
                String value = barcode.getRawValue();
                if (value != null && !value.trim().isEmpty()) return value;
            }
        }
        return null;
    }

    /** 相机与相册共用一次交付，避免两边同时回调。 */
    private void deliver(String value) {
        if (!delivered.compareAndSet(false, true)) return;
        runOnUiThread(() -> {
            Intent result = new Intent();
            result.putExtra(EXTRA_QR_TEXT, value);
            setResult(RESULT_OK, result);
            finish();
        });
    }
}
