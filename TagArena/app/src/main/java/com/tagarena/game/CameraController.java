package com.tagarena.game;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.os.Handler;
import android.os.Looper;
import android.util.Size;
import android.view.Surface;
import android.view.TextureView;
import android.view.WindowManager;

import java.util.Collections;

/** Peeche wale camera ka preview. Permission milne ke baad hi start() kaam karta hai. */
public class CameraController implements TextureView.SurfaceTextureListener {

    private final Context context;
    private final TextureView view;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private CameraDevice camera;
    private CameraCaptureSession session;
    private CaptureRequest.Builder previewRequest;
    private Surface surface;
    private Size size = new Size(1280, 720);
    private boolean wanted;
    private boolean opening;
    private boolean hasFlash;
    private boolean torchOn;

    public CameraController(Context context, TextureView view) {
        this.context = context;
        this.view = view;
        view.setSurfaceTextureListener(this);
    }

    public void start() {
        wanted = true;
        if (view.isAvailable()) open();
    }

    public void stop() {
        wanted = false;
        torchOn = false;
        if (session != null) session.close();
        if (camera != null) camera.close();
        if (surface != null) surface.release();
        session = null;
        previewRequest = null;
        camera = null;
        surface = null;
    }

    public boolean toggleTorch() {
        if (!hasFlash || session == null || previewRequest == null) return false;
        torchOn = !torchOn;
        previewRequest.set(CaptureRequest.FLASH_MODE,
                torchOn ? CaptureRequest.FLASH_MODE_TORCH : CaptureRequest.FLASH_MODE_OFF);
        try {
            session.setRepeatingRequest(previewRequest.build(), null, handler);
        } catch (CameraAccessException | IllegalStateException e) {
            torchOn = false;
        }
        return torchOn;
    }

    /** Screen ke beech ka square, color pehchanne ke liye. */
    public int[] centerPixels() {
        if (camera == null || !view.isAvailable()) return new int[0];
        Bitmap frame = view.getBitmap(96, 54); // chhoti image, jaldi banti hai
        if (frame == null) return new int[0];
        int side = 8;
        int[] pixels = new int[side * side];
        frame.getPixels(pixels, 0, side, 48 - side / 2, 27 - side / 2, side, side);
        frame.recycle();
        return pixels;
    }

    @SuppressLint("MissingPermission")
    private void open() {
        if (camera != null || opening) return;
        CameraManager manager =
                (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
        try {
            for (String id : manager.getCameraIdList()) {
                CameraCharacteristics info = manager.getCameraCharacteristics(id);
                Integer facing = info.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != CameraCharacteristics.LENS_FACING_BACK) continue;

                StreamConfigurationMap map =
                        info.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map == null) continue;
                Boolean flash = info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                hasFlash = flash != null && flash;
                size = chooseSize(map.getOutputSizes(SurfaceTexture.class));
                opening = true;
                manager.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice device) {
                        opening = false;
                        if (!wanted) {
                            device.close();
                            return;
                        }
                        camera = device;
                        preview();
                    }

                    @Override public void onDisconnected(CameraDevice device) {
                        opening = false;
                        device.close();
                        camera = null;
                    }

                    @Override public void onError(CameraDevice device, int error) {
                        onDisconnected(device);
                    }
                }, handler);
                return;
            }
        } catch (CameraAccessException | SecurityException e) {
            opening = false;
        }
    }

    private Size chooseSize(Size[] sizes) {
        Size best = sizes[0];
        long target = 1280L * 720;
        for (Size s : sizes) {
            long diff = Math.abs((long) s.getWidth() * s.getHeight() - target);
            long bestDiff = Math.abs((long) best.getWidth() * best.getHeight() - target);
            if (diff < bestDiff) best = s;
        }
        return best;
    }

    private void preview() {
        SurfaceTexture texture = view.getSurfaceTexture();
        if (texture == null || camera == null) return;
        texture.setDefaultBufferSize(size.getWidth(), size.getHeight());
        transform(view.getWidth(), view.getHeight());
        if (surface != null) surface.release();
        surface = new Surface(texture);
        try {
            CaptureRequest.Builder request =
                    camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            previewRequest = request;
            request.addTarget(surface);
            CameraManager manager =
                    (CameraManager) context.getSystemService(Context.CAMERA_SERVICE);
            Float closest = manager.getCameraCharacteristics(camera.getId())
                    .get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE);
            if (closest != null && closest > 0) {
                // focus lagbhag 2.5 meter par fix, baar baar adjust nahi hoga
                request.set(CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_OFF);
                request.set(CaptureRequest.LENS_FOCUS_DISTANCE, Math.min(0.4f, closest));
            } else {
                request.set(CaptureRequest.CONTROL_AF_MODE,
                        CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            }
            camera.createCaptureSession(Collections.singletonList(surface),
                    new CameraCaptureSession.StateCallback() {
                        @Override public void onConfigured(CameraCaptureSession s) {
                            if (camera == null) return;
                            session = s;
                            try {
                                s.setRepeatingRequest(request.build(), null, handler);
                            } catch (CameraAccessException | IllegalStateException ignored) {}
                        }

                        @Override public void onConfigureFailed(CameraCaptureSession s) {}
                    }, handler);
        } catch (CameraAccessException | IllegalStateException ignored) {}
    }

    /** Landscape me preview ko seedha aur bina khiche dikhata hai. */
    private void transform(int width, int height) {
        WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
        int rotation = wm.getDefaultDisplay().getRotation();
        if (rotation != Surface.ROTATION_90 && rotation != Surface.ROTATION_270) return;

        Matrix matrix = new Matrix();
        RectF viewRect = new RectF(0, 0, width, height);
        RectF buffer = new RectF(0, 0, size.getHeight(), size.getWidth());
        float cx = viewRect.centerX();
        float cy = viewRect.centerY();
        buffer.offset(cx - buffer.centerX(), cy - buffer.centerY());
        matrix.setRectToRect(viewRect, buffer, Matrix.ScaleToFit.FILL);
        float scale = Math.max((float) height / size.getHeight(),
                (float) width / size.getWidth());
        matrix.postScale(scale, scale, cx, cy);
        matrix.postRotate(90 * (rotation - 2), cx, cy);
        view.setTransform(matrix);
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) {
        if (wanted) open();
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) {
        transform(w, h);
    }

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) {
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture t) {}
}