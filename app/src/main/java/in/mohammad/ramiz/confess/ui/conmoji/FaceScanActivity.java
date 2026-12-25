package in.mohammad.ramiz.confess.ui.conmoji;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.graphics.Matrix;
import android.graphics.PointF;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Size;
import android.view.View;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.core.resolutionselector.ResolutionSelector;
import androidx.camera.core.resolutionselector.ResolutionStrategy;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.core.content.ContextCompat;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.mlkit.common.MlKitException;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.face.Face;
import com.google.mlkit.vision.face.FaceContour;
import com.google.mlkit.vision.face.FaceDetection;
import com.google.mlkit.vision.face.FaceDetector;
import com.google.mlkit.vision.face.FaceDetectorOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.databinding.ActivityFaceScanBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.components.AvatarSpec;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;

/**
 * The Conmoji selfie: one look at the front camera, taken by itself once the face is straight,
 * centred and close enough for about a second (or a photo from the gallery). ML Kit's face detector
 * outlines the face on the phone and {@link FaceMatch} picks the closest avatar parts.
 *
 * The detector lives in Google Play services, not in our APK. The Play Store fetches it when Confess
 * is installed (see the manifest); on a phone that hasn't got it yet, the first try fetches it and
 * this screen says so until it's ready.
 *
 * Pictures never leave this screen and are never stored. Returns {@link #EXTRA_SPECS}: the matched
 * avatar ("av1:…") with different haircuts, most likely first.
 */
public class FaceScanActivity extends BaseActivity {

    public static final String EXTRA_SPECS = "conmoji_specs";
    private static final String EXTRA_FROM = "from", EXTRA_NO_SESSION = "no_session", EXTRA_PHOTO = "photo";

    private static final int FRAMES = 10;
    private static final long FRAME_GAP_MS = 90;

    private ActivityFaceScanBinding b;
    private final ExecutorService analysis = Executors.newSingleThreadExecutor();
    private FaceDetector detector;
    private FaceMatch.Collector collector = new FaceMatch.Collector();
    private AvatarSpec from;
    private long lastAccepted, lastGood;
    private boolean finished, readingPhoto;
    private volatile boolean busy;

    private final ActivityResultLauncher<String> permission = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) startCamera();
                else b.noCamera.setVisibility(View.VISIBLE);          // a photo still works
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> picker = registerForActivityResult(
            new ActivityResultContracts.PickVisualMedia(), this::onPhoto);

    /** @param from the avatar whose clothes, backdrop and accessories to keep, or null */
    @NonNull
    public static Intent intent(@NonNull Context ctx, @Nullable String from, boolean photo, boolean noSession) {
        return new Intent(ctx, FaceScanActivity.class).putExtra(EXTRA_FROM, from)
                .putExtra(EXTRA_PHOTO, photo).putExtra(EXTRA_NO_SESSION, noSession);
    }

    @Override
    protected boolean requiresSession() {
        return !getIntent().getBooleanExtra(EXTRA_NO_SESSION, false);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityFaceScanBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, true);
        from = AvatarSpec.parse(getIntent().getStringExtra(EXTRA_FROM));
        b.close.setOnClickListener(v -> finish());
        b.photo.setOnClickListener(v -> pick());

        detector = FaceDetection.getClient(new FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
                .build());
        say(R.string.scan_no_face);

        if (savedInstanceState == null && getIntent().getBooleanExtra(EXTRA_PHOTO, false)) {
            b.noCamera.setVisibility(View.VISIBLE);
            b.noCamera.setText("");
            pick();
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            startCamera();
        } else {
            permission.launch(Manifest.permission.CAMERA);
        }
    }

    // ── Camera ───────────────────────────────────────────────────────────────

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            if (isFinishing() || isDestroyed()) return;
            try {
                ProcessCameraProvider provider = future.get();
                Preview preview = new Preview.Builder().build();
                preview.setSurfaceProvider(b.preview.getSurfaceProvider());
                ImageAnalysis use = new ImageAnalysis.Builder()
                        .setResolutionSelector(new ResolutionSelector.Builder()
                                .setResolutionStrategy(new ResolutionStrategy(new Size(640, 480),
                                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                                .build())
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                        .build();
                use.setAnalyzer(analysis, this::analyze);
                provider.unbindAll();
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, preview, use);
                b.noCamera.setVisibility(View.GONE);
            } catch (Exception e) {
                b.noCamera.setText(R.string.scan_camera_failed);
                b.noCamera.setVisibility(View.VISIBLE);
            }
        }, ContextCompat.getMainExecutor(this));
    }

    /** Camera thread: upright bitmap → face outlines → (main thread) use the frame. */
    private void analyze(@NonNull ImageProxy proxy) {
        if (finished || busy || readingPhoto) { proxy.close(); return; }
        busy = true;
        Bitmap upright;
        try {
            Bitmap raw = proxy.toBitmap();
            int rot = proxy.getImageInfo().getRotationDegrees();
            if (rot != 0) {
                Matrix m = new Matrix();
                m.postRotate(rot);
                upright = Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
            } else {
                upright = raw;
            }
        } catch (RuntimeException e) {
            busy = false;
            proxy.close();
            return;
        }
        proxy.close();
        detector.process(InputImage.fromBitmap(upright, 0))
                .addOnSuccessListener(faces -> onFrame(faces, upright))
                .addOnFailureListener(e -> {
                    if (!finished && !readingPhoto && notReady(e)) say(R.string.scan_getting_ready);
                })
                .addOnCompleteListener(t -> busy = false);
    }

    /** Play services is still fetching the face detector: asking again in a moment works. */
    private static boolean notReady(@NonNull Exception e) {
        return e instanceof MlKitException && ((MlKitException) e).getErrorCode() == MlKitException.UNAVAILABLE;
    }

    private void onFrame(@NonNull List<Face> faces, @NonNull Bitmap frame) {
        if (finished || isFinishing() || readingPhoto) return;
        if (faces.isEmpty()) { notYet(R.string.scan_no_face); return; }
        FaceFit.Points p = outlined(faces);
        if (p == null) { notYet(R.string.scan_no_face); return; }

        float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = 0f, bottom = 0f;
        for (float[] q : p.oval) {
            left = Math.min(left, q[0]);
            right = Math.max(right, q[0]);
            top = Math.min(top, q[1]);
            bottom = Math.max(bottom, q[1]);
        }
        float cx = (left + right) / 2f / frame.getWidth(), cy = (top + bottom) / 2f / frame.getHeight();
        float size = (bottom - top) / frame.getHeight();
        if (size < 0.33f) { notYet(R.string.scan_closer); return; }
        if (size > 0.68f) { notYet(R.string.scan_further); return; }     // the hair has to be in the picture too
        if (Math.abs(cx - 0.5f) > 0.2f || Math.abs(cy - 0.5f) > 0.22f) { notYet(R.string.scan_centre); return; }
        if (Math.abs(p.yaw) > 9 || Math.abs(p.pitch) > 14) { notYet(R.string.scan_step_front); return; }

        b.guide.setFaceOk(true);
        say(R.string.scan_hold);
        long now = SystemClock.uptimeMillis();
        lastGood = now;
        if (now - lastAccepted < FRAME_GAP_MS) return;
        lastAccepted = now;
        collector.add(p, frame);
        b.guide.setProgress(collector.frames() / (float) FRAMES);
        if (collector.frames() >= FRAMES) finishWith(collector);
    }

    /** Not a usable frame. Looking away for a while starts over, so one face makes the whole match. */
    private void notYet(@StringRes int why) {
        b.guide.setFaceOk(false);
        say(why);
        if (collector.frames() > 0 && SystemClock.uptimeMillis() - lastGood > 2500) {
            collector = new FaceMatch.Collector();
            b.guide.setProgress(0f);
        }
    }

    // ── A photo from the gallery ─────────────────────────────────────────────

    private void pick() {
        picker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE).build());
    }

    private void onPhoto(@Nullable Uri uri) {
        if (uri == null) {
            if (getIntent().getBooleanExtra(EXTRA_PHOTO, false)) finish();
            return;
        }
        readingPhoto = true;
        b.building.setVisibility(View.VISIBLE);
        say(R.string.scan_building);
        analysis.execute(() -> {
            Bitmap photo;
            try {
                photo = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri), (d, info, s) -> {
                    int longest = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                    d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);          // we read its pixels
                    if (longest > 1280) d.setTargetSampleSize((int) Math.ceil(longest / 1280f));
                });
            } catch (java.io.IOException | RuntimeException e) {
                runOnUiThread(() -> photoFailed(R.string.scan_photo_failed));
                return;
            }
            final Bitmap bmp = photo;
            detector.process(InputImage.fromBitmap(bmp, 0))
                    .addOnSuccessListener(faces -> onPhotoFaces(faces, bmp))
                    .addOnFailureListener(e -> photoFailed(notReady(e) ? R.string.scan_photo_wait : R.string.scan_photo_failed));
        });
    }

    private void onPhotoFaces(@NonNull List<Face> faces, @NonNull Bitmap photo) {
        if (finished || isFinishing()) return;
        if (faces.isEmpty()) { photoFailed(R.string.scan_photo_no_face); return; }
        FaceFit.Points p = outlined(faces);
        if (p == null) { photoFailed(R.string.scan_photo_no_face); return; }
        if (Math.abs(p.yaw) > 22 || Math.abs(p.pitch) > 25) { photoFailed(R.string.scan_photo_turned); return; }
        FaceMatch.Collector one = new FaceMatch.Collector();
        one.add(p, photo);
        if (one.frames() == 0) { photoFailed(R.string.scan_photo_no_face); return; }
        finishWith(one);
    }

    private void photoFailed(@StringRes int why) {
        if (isFinishing() || isDestroyed()) return;
        readingPhoto = false;
        b.building.setVisibility(View.GONE);
        say(why);
        Haptics.reject(this);
        if (getIntent().getBooleanExtra(EXTRA_PHOTO, false)) {
            Toast.makeText(this, why, Toast.LENGTH_LONG).show();
            finish();
        }
    }

    // ── Done ─────────────────────────────────────────────────────────────────

    private void finishWith(@NonNull FaceMatch.Collector c) {
        FaceMatch.Result r = c.match(from);
        if (r == null) return;
        finished = true;
        ArrayList<String> specs = new ArrayList<>();
        for (AvatarSpec s : r.candidates) specs.add(s.encode());
        b.guide.setProgress(1f);
        b.building.setVisibility(View.VISIBLE);
        say(R.string.scan_building);
        Haptics.click(this);
        setResult(RESULT_OK, new Intent().putStringArrayListExtra(EXTRA_SPECS, specs));
        b.getRoot().postDelayed(this::finish, 420);                    // let the ring close
    }

    private void say(@StringRes int text) {
        b.instruction.setText(text);
    }

    /** The face with outlines: ML Kit draws them only on the most prominent one. */
    @Nullable
    private static FaceFit.Points outlined(@NonNull List<Face> faces) {
        for (Face face : faces) {
            FaceFit.Points p = outlines(face);
            if (p.complete()) return p;
        }
        return null;
    }

    /** ML Kit's outlines as plain arrays; any it left out stay null. */
    @NonNull
    private static FaceFit.Points outlines(@NonNull Face face) {
        FaceFit.Points p = new FaceFit.Points();
        p.oval = line(face, FaceContour.FACE);
        p.eyeA = line(face, FaceContour.LEFT_EYE);
        p.eyeB = line(face, FaceContour.RIGHT_EYE);
        p.browTopA = line(face, FaceContour.LEFT_EYEBROW_TOP);
        p.browBottomA = line(face, FaceContour.LEFT_EYEBROW_BOTTOM);
        p.browTopB = line(face, FaceContour.RIGHT_EYEBROW_TOP);
        p.browBottomB = line(face, FaceContour.RIGHT_EYEBROW_BOTTOM);
        p.upperLipTop = line(face, FaceContour.UPPER_LIP_TOP);
        p.upperLipBottom = line(face, FaceContour.UPPER_LIP_BOTTOM);
        p.lowerLipTop = line(face, FaceContour.LOWER_LIP_TOP);
        p.lowerLipBottom = line(face, FaceContour.LOWER_LIP_BOTTOM);
        p.noseBridge = line(face, FaceContour.NOSE_BRIDGE);
        p.noseBottom = line(face, FaceContour.NOSE_BOTTOM);
        p.yaw = face.getHeadEulerAngleY();
        p.pitch = face.getHeadEulerAngleX();
        return p;
    }

    @Nullable
    private static float[][] line(@NonNull Face face, int which) {
        FaceContour c = face.getContour(which);
        if (c == null) return null;
        List<PointF> pts = c.getPoints();
        float[][] out = new float[pts.size()][];
        for (int i = 0; i < out.length; i++) out[i] = new float[]{pts.get(i).x, pts.get(i).y};
        return out;
    }

    @Override
    protected void onDestroy() {
        finished = true;
        if (detector != null) detector.close();
        analysis.shutdown();
        super.onDestroy();
    }
}
