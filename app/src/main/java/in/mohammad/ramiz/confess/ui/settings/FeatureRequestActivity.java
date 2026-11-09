package in.mohammad.ramiz.confess.ui.settings;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Size;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.snackbar.Snackbar;
import com.google.gson.JsonObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import in.mohammad.ramiz.confess.BuildConfig;
import in.mohammad.ramiz.confess.R;
import in.mohammad.ramiz.confess.core.Haptics;
import in.mohammad.ramiz.confess.data.api.ApiCallback;
import in.mohammad.ramiz.confess.data.api.ApiClient;
import in.mohammad.ramiz.confess.data.api.ApiException;
import in.mohammad.ramiz.confess.data.api.Calls;
import in.mohammad.ramiz.confess.databinding.ActivityFeatureRequestBinding;
import in.mohammad.ramiz.confess.ui.base.BaseActivity;
import in.mohammad.ramiz.confess.ui.util.EdgeInsets;
import in.mohammad.ramiz.confess.ui.util.SimpleTextWatcher;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.RequestBody;

/**
 * Feedback: an idea or a bug report (POST feedback/submit, multipart). Old: FeatureDemand.
 *
 * <p>Idea / Bug at the top changes the questions. Both: a short title, where in the app, and a
 * description. Ideas: how it would help and how much they want it. Bugs: steps, what they expected
 * and how often. Up to 3 screenshots (shrunk to ≤2000 px JPEG here; the server strips metadata and
 * keeps them in PixelVault), and the phone / Android / app version unless they switch it off. The
 * server mails them a copy from "Feature Request" with a reference number.
 *
 * <p>Open on the bug side with {@code EXTRA_KIND = KIND_BUG} (Settings → Report a bug).
 */
public class FeatureRequestActivity extends BaseActivity {

    public static final String EXTRA_KIND = "feedback_kind";
    public static final String KIND_FEATURE = "feature";
    public static final String KIND_BUG = "bug";

    private static final int MAX_SHOTS = 3;
    private static final int SHOT_MAX_SIDE = 2000;

    private ActivityFeatureRequestBinding b;
    private boolean sending;
    private final List<byte[]> shots = new ArrayList<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private ActivityResultLauncher<PickVisualMediaRequest> picker;

    public static Intent bug(@NonNull Context ctx) {
        return new Intent(ctx, FeatureRequestActivity.class).putExtra(EXTRA_KIND, KIND_BUG);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        b = ActivityFeatureRequestBinding.inflate(getLayoutInflater());
        setContentView(b.getRoot());
        EdgeInsets.padTop(b.topBar);
        EdgeInsets.padBottom(b.bottom, true);

        picker = registerForActivityResult(new ActivityResultContracts.PickMultipleVisualMedia(MAX_SHOTS),
                this::onPicked);

        b.back.setOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());
        SimpleTextWatcher watch = new SimpleTextWatcher(t -> update());
        b.titleInput.addTextChangedListener(watch);
        b.textInput.addTextChangedListener(watch);
        b.kind.setOnCheckedStateChangeListener((g, ids) -> {
            Haptics.tick(this);
            showKind();
        });
        b.areas.setOnCheckedStateChangeListener((g, ids) -> Haptics.tick(this));
        b.importance.setOnCheckedStateChangeListener((g, ids) -> Haptics.tick(this));
        b.frequency.setOnCheckedStateChangeListener((g, ids) -> Haptics.tick(this));
        b.addShot.setOnClickListener(v -> pickShots());
        b.deviceText.setText(deviceLine());
        b.send.setOnClickListener(v -> send());

        if (KIND_BUG.equals(getIntent().getStringExtra(EXTRA_KIND))) b.kindBug.setChecked(true);
        showKind();
        update();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }

    private boolean isBug() {
        return b.kind.getCheckedChipId() == R.id.kindBug;
    }

    /** Swap the questions (and wording) for an idea or a bug. */
    private void showKind() {
        boolean bug = isBug();
        b.title.setText(bug ? R.string.feedback_title_bug : R.string.feature_title);
        b.lead.setText(bug ? R.string.feedback_lead_bug : R.string.feature_lead);
        b.leadSub.setText(bug ? R.string.feedback_sub_bug : R.string.feedback_sub_feature);
        b.textLabel.setText(bug ? R.string.feedback_label_text_bug : R.string.feedback_label_text_feature);
        b.textInput.setHint(bug ? R.string.feedback_ph_text_bug : R.string.feedback_ph_text_feature);
        b.titleInput.setHint(bug ? R.string.feedback_ph_title_bug : R.string.feedback_ph_title_feature);
        b.featurePart.setVisibility(bug ? View.GONE : View.VISIBLE);
        b.bugPart.setVisibility(bug ? View.VISIBLE : View.GONE);
        if (!sending) b.send.setText(bug ? R.string.feedback_send_bug : R.string.feature_send);
    }

    private static String text(@Nullable CharSequence c) {
        return c == null ? "" : c.toString().trim();
    }

    private void update() {
        b.send.setEnabled(!sending && text(b.titleInput.getText()).length() >= 3 && !text(b.textInput.getText()).isEmpty());
    }

    // ── Screenshots ───────────────────────────────────────────────────────

    private void pickShots() {
        if (shots.size() >= MAX_SHOTS) return;
        picker.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
    }

    private void onPicked(@NonNull List<Uri> uris) {
        int room = MAX_SHOTS - shots.size();
        List<Uri> take = uris.subList(0, Math.min(room, uris.size()));
        for (Uri uri : take) {
            io.execute(() -> {
                byte[] jpeg = null;
                Bitmap thumb = null;
                try {
                    Bitmap full = decode(uri, SHOT_MAX_SIDE);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    full.compress(Bitmap.CompressFormat.JPEG, 85, out);
                    jpeg = out.toByteArray();
                    thumb = decode(uri, 320);
                    full.recycle();
                } catch (Exception | OutOfMemoryError e) {
                    jpeg = null;
                }
                final byte[] data = jpeg;
                final Bitmap preview = thumb;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (data == null) {
                        Snackbar.make(b.getRoot(), R.string.feedback_shot_failed, Snackbar.LENGTH_SHORT)
                                .setAnchorView(b.bottom).show();
                        return;
                    }
                    if (shots.size() >= MAX_SHOTS) return;
                    shots.add(data);
                    addTile(data, preview);
                });
            });
        }
    }

    /** Decoded and scaled down so its longer side is at most maxSide (no EXIF carried over). */
    private Bitmap decode(@NonNull Uri uri, int maxSide) throws Exception {
        ImageDecoder.Source src = ImageDecoder.createSource(getContentResolver(), uri);
        return ImageDecoder.decodeBitmap(src, (decoder, info, s) -> {
            Size size = info.getSize();
            int w = size.getWidth(), h = size.getHeight();
            float scale = Math.min(1f, maxSide / (float) Math.max(w, h));
            decoder.setTargetSize(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    private void addTile(@NonNull byte[] data, @Nullable Bitmap preview) {
        FrameLayout tile = new FrameLayout(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(88), dp(132));
        lp.setMarginEnd(dp(8));
        tile.setLayoutParams(lp);
        tile.setBackgroundResource(R.drawable.bg_plate);
        tile.setClipToOutline(true);

        ImageView img = new ImageView(this);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (preview != null) img.setImageBitmap(preview);
        tile.addView(img, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT));

        ImageView remove = new ImageView(this);
        remove.setImageResource(R.drawable.ic_close);
        remove.setColorFilter(0xFFFFFFFF);
        remove.setBackgroundResource(R.drawable.bg_shot_remove);
        remove.setPadding(dp(6), dp(6), dp(6), dp(6));
        remove.setContentDescription(getString(R.string.feedback_remove_shot));
        FrameLayout.LayoutParams rp = new FrameLayout.LayoutParams(dp(28), dp(28));
        rp.gravity = android.view.Gravity.TOP | android.view.Gravity.END;
        rp.setMargins(0, dp(4), dp(4), 0);
        tile.addView(remove, rp);
        remove.setOnClickListener(v -> {
            shots.remove(data);
            b.shots.removeView(tile);
            refreshAdd();
        });

        b.shots.addView(tile, b.shots.indexOfChild(b.addShot));
        refreshAdd();
    }

    private void refreshAdd() {
        b.addShot.setVisibility(shots.size() >= MAX_SHOTS ? View.GONE : View.VISIBLE);
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    // ── Device ────────────────────────────────────────────────────────────

    private static String model() {
        String maker = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER;
        String model = Build.MODEL == null ? "" : Build.MODEL;
        if (!maker.isEmpty() && !model.toLowerCase(Locale.ROOT).startsWith(maker.toLowerCase(Locale.ROOT))) {
            maker = Character.toUpperCase(maker.charAt(0)) + maker.substring(1);
            return maker + " " + model;
        }
        return model;
    }

    private String deviceLine() {
        return model() + " · Android " + Build.VERSION.RELEASE + " · Confess " + BuildConfig.VERSION_NAME;
    }

    // ── Send ──────────────────────────────────────────────────────────────

    private String area() {
        int id = b.areas.getCheckedChipId();
        if (id == R.id.areaFeed) return "feed";
        if (id == R.id.areaWhispers) return "whispers";
        if (id == R.id.areaBooks) return "books";
        if (id == R.id.areaStories) return "stories";
        if (id == R.id.areaProfile) return "profile";
        if (id == R.id.areaPrivacy) return "privacy";
        if (id == R.id.areaComments) return "comments";
        if (id == R.id.areaNotifications) return "notifications";
        return "other";
    }

    private JsonObject payload() {
        boolean bug = isBug();
        JsonObject p = new JsonObject();
        p.addProperty("kind", bug ? KIND_BUG : KIND_FEATURE);
        p.addProperty("title", text(b.titleInput.getText()));
        p.addProperty("area", area());
        p.addProperty("text", text(b.textInput.getText()));
        if (bug) {
            put(p, "steps", text(b.stepsInput.getText()));
            put(p, "expected", text(b.expectedInput.getText()));
            int f = b.frequency.getCheckedChipId();
            if (f == R.id.freqAlways) p.addProperty("frequency", "always");
            else if (f == R.id.freqSometimes) p.addProperty("frequency", "sometimes");
            else if (f == R.id.freqOnce) p.addProperty("frequency", "once");
        } else {
            put(p, "why", text(b.whyInput.getText()));
            int i = b.importance.getCheckedChipId();
            if (i == R.id.impNice) p.addProperty("importance", "nice");
            else if (i == R.id.impOften) p.addProperty("importance", "often");
            else if (i == R.id.impNeed) p.addProperty("importance", "need");
        }
        if (b.deviceSwitch.isChecked()) {
            JsonObject d = new JsonObject();
            d.addProperty("app", BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
            d.addProperty("android", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
            d.addProperty("model", model());
            d.addProperty("locale", Locale.getDefault().toLanguageTag());
            p.add("device", d);
        }
        return p;
    }

    private static void put(JsonObject o, String k, String v) {
        if (!v.isEmpty()) o.addProperty(k, v);
    }

    private void send() {
        if (sending) return;
        if (text(b.titleInput.getText()).length() < 3) {
            b.titleLayout.setError(getString(R.string.feedback_need_title));
            return;
        }
        b.titleLayout.setError(null);
        sending = true;
        b.send.setText(R.string.feature_sending);
        update();

        RequestBody json = RequestBody.create(payload().toString(), MediaType.get("application/json; charset=utf-8"));
        List<MultipartBody.Part> files = new ArrayList<>();
        for (int i = 0; i < shots.size(); i++) {
            files.add(MultipartBody.Part.createFormData("files", "screenshot-" + (i + 1) + ".jpg",
                    RequestBody.create(shots.get(i), MediaType.get("image/jpeg"))));
        }
        Calls.enqueue(ApiClient.uploads().submitFeedback(json, files), new ApiCallback<JsonObject>() {
            @Override public void onSuccess(JsonObject data) {
                Haptics.click(FeatureRequestActivity.this);
                String ref = data != null && data.has("ref") ? data.get("ref").getAsString() : "";
                Toast.makeText(FeatureRequestActivity.this,
                        ref.isEmpty() ? getString(R.string.feature_sent) : getString(R.string.feedback_sent_ref, ref),
                        Toast.LENGTH_LONG).show();
                finish();
            }

            @Override public void onError(ApiException e) {
                sending = false;
                showKind();
                update();
                Snackbar.make(b.getRoot(), e.userMessage(FeatureRequestActivity.this), Snackbar.LENGTH_LONG)
                        .setAnchorView(b.bottom).show();
            }
        });
    }
}
