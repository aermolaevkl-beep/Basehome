package com.example.basehome;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.content.res.Configuration;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WifiCoverageActivity extends AppCompatActivity {
    private static final String PREFS = "wifi_coverage";
    private static final String DATA = "survey_json";
    private final ExecutorService sampleExecutor = Executors.newSingleThreadExecutor();
    private final Handler liveHandler = new Handler(Looper.getMainLooper());
    private final Runnable liveRefresh = new Runnable() {
        @Override public void run() {
            updateLiveSignal();
            liveHandler.postDelayed(this, 1500);
        }
    };
    private final List<Measurement> measurements = new ArrayList<>();
    private final List<List<PointF>> sketchStrokes = new ArrayList<>();
    private List<PointF> activeStroke;
    private boolean drawingMode;
    private MaterialButton measureModeButton;
    private MaterialButton drawModeButton;
    private TextView mapHintView;
    private SharedPreferences preferences;
    private String surveyName;
    private String planUri;
    private CoverageMapView mapView;
    private TextView statusView;
    private ActivityResultLauncher<String> locationPermissionLauncher;
    private float pendingX;
    private float pendingY;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        preferences = getSharedPreferences(PREFS, MODE_PRIVATE);
        restoreSurvey();
        if (savedInstanceState != null) {
            drawingMode = savedInstanceState.getBoolean("drawing_mode", false);
        }
        locationPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) measureAt(pendingX, pendingY);
                    else showMessage(getString(R.string.diagnostic_wifi_permission_denied));
                });
        setContentView(createScreen());
    }

    private View createScreen() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurface));

        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle(R.string.diagnostic_coverage_title);
        toolbar.setTitleTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge);
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        toolbar.setNavigationContentDescription(android.R.string.cancel);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurface));
        toolbar.setPadding(0, 0, 0, 0);
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            int topInset = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
            int bottomInset = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            view.setPadding(view.getPaddingLeft(), topInset, view.getPaddingRight(), bottomInset);
            return insets;
        });

        LinearLayout workspace = new LinearLayout(this);
        workspace.setOrientation(landscape ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        workspace.setPadding(dp(12), dp(8), dp(12), dp(12));
        root.addView(workspace, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        int controlWidth = (int) (getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density);
        if (landscape) {
            workspace.addView(controls, new LinearLayout.LayoutParams(dp(Math.min(320, Math.max(260, controlWidth / 3))), -1));
        } else {
            workspace.addView(controls, new LinearLayout.LayoutParams(-1, -2));
        }
        buildControls(controls, landscape);

        mapView = new CoverageMapView(this);
        MaterialCardView mapCard = new MaterialCardView(this);
        mapCard.setRadius(dp(20));
        mapCard.setCardElevation(dp(1));
        mapCard.setStrokeWidth(dp(1));
        mapCard.setStrokeColor(resolveThemeColor(com.google.android.material.R.attr.colorOutlineVariant));
        mapCard.setCardBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurfaceContainerLow));
        mapCard.setClipToOutline(true);
        mapCard.addView(mapView, new MaterialCardView.LayoutParams(-1, -1));
        LinearLayout.LayoutParams mapParams = landscape
                ? new LinearLayout.LayoutParams(0, -1, 1f)
                : new LinearLayout.LayoutParams(-1, 0, 1f);
        if (landscape) mapParams.setMarginStart(dp(12));
        else mapParams.topMargin = dp(8);
        workspace.addView(mapCard, mapParams);

        updateStatus();
        loadPlan();
        setDrawingMode(drawingMode);
        liveHandler.removeCallbacks(liveRefresh);
        liveHandler.post(liveRefresh);
        return root;
    }

    private void buildControls(LinearLayout controls, boolean landscape) {
        TextView intro = new TextView(this);
        intro.setText(R.string.coverage_instructions);
        intro.setTextSize(landscape ? 13 : 14);
        intro.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
        intro.setPadding(dp(4), dp(2), dp(4), dp(8));
        controls.addView(intro);

        LinearLayout modeRow = new LinearLayout(this);
        modeRow.setOrientation(LinearLayout.HORIZONTAL);
        modeRow.setPadding(0, dp(8), 0, 0);
        measureModeButton = new MaterialButton(this);
        measureModeButton.setText(R.string.coverage_mode_measure);
        measureModeButton.setTextSize(13);
        measureModeButton.setCheckable(true);
        modeRow.addView(measureModeButton, new LinearLayout.LayoutParams(0, dp(48), 1f));
        drawModeButton = new MaterialButton(this);
        drawModeButton.setText(R.string.coverage_mode_draw);
        drawModeButton.setTextSize(13);
        drawModeButton.setCheckable(true);
        LinearLayout.LayoutParams drawModeParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        drawModeParams.setMarginStart(dp(8));
        modeRow.addView(drawModeButton, drawModeParams);
        controls.addView(modeRow);
        measureModeButton.setOnClickListener(v -> setDrawingMode(false));
        drawModeButton.setOnClickListener(v -> setDrawingMode(true));

        LinearLayout sketchActions = new LinearLayout(this);
        sketchActions.setOrientation(LinearLayout.HORIZONTAL);
        sketchActions.setPadding(0, dp(4), 0, 0);
        MaterialButton undoStroke = new MaterialButton(this);
        undoStroke.setText(R.string.coverage_undo_stroke);
        undoStroke.setTextSize(13);
        undoStroke.setOnClickListener(v -> undoLastStroke());
        sketchActions.addView(undoStroke, new LinearLayout.LayoutParams(0, dp(48), 1f));
        MaterialButton clearSketch = new MaterialButton(this);
        clearSketch.setText(R.string.coverage_clear_sketch);
        clearSketch.setTextSize(13);
        clearSketch.setOnClickListener(v -> confirmClearSketch());
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(0, dp(48), 1f);
        clearParams.setMarginStart(dp(8));
        sketchActions.addView(clearSketch, clearParams);
        controls.addView(sketchActions);

        LinearLayout clearMeasurementsRow = new LinearLayout(this);
        clearMeasurementsRow.setGravity(Gravity.END);
        clearMeasurementsRow.setPadding(0, dp(2), 0, 0);
        MaterialButton clearMeasurements = new MaterialButton(this);
        clearMeasurements.setText(R.string.coverage_clear_measurements);
        clearMeasurements.setTextSize(12);
        clearMeasurements.setOnClickListener(v -> confirmClearMeasurements());
        clearMeasurementsRow.addView(clearMeasurements, new LinearLayout.LayoutParams(-2, dp(42)));
        controls.addView(clearMeasurementsRow);

        MaterialCardView infoCard = new MaterialCardView(this);
        infoCard.setRadius(dp(16));
        infoCard.setCardElevation(0);
        infoCard.setCardBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurfaceContainerLow));
        LinearLayout infoContent = new LinearLayout(this);
        infoContent.setOrientation(LinearLayout.VERTICAL);
        infoContent.setPadding(dp(14), dp(10), dp(14), dp(10));
        statusView = new TextView(this);
        statusView.setTextSize(14);
        statusView.setTextColor(resolveThemeColor(android.R.attr.textColorPrimary));
        infoContent.addView(statusView);
        TextView legend = new TextView(this);
        legend.setText(R.string.coverage_legend);
        legend.setTextSize(12);
        legend.setPadding(0, dp(6), 0, 0);
        legend.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
        infoContent.addView(legend);
        infoCard.addView(infoContent);
        LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(-1, -2);
        infoParams.topMargin = dp(10);
        controls.addView(infoCard, infoParams);

        mapHintView = new TextView(this);
        mapHintView.setTextSize(12);
        mapHintView.setPadding(dp(4), dp(4), dp(4), 0);
        mapHintView.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
        controls.addView(mapHintView);
    }

    private void updateLiveSignal() {
        if (statusView == null || isFinishing() || isDestroyed()) return;
        WifiInfo info = currentWifiInfo();
        if (info == null || info.getRssi() <= -127) {
            statusView.setText(getString(R.string.coverage_live_no_wifi) + "\n"
                    + getString(R.string.coverage_status,
                    surveyName == null ? getString(R.string.coverage_default_survey) : surveyName,
                    measurements.size()));
            return;
        }
        int channel = info.getFrequency() > 0 ? channelFor(info.getFrequency()) : -1;
        String channelText = channel > 0 ? Integer.toString(channel)
                : getString(R.string.coverage_channel_unknown_short);
        statusView.setText(getString(R.string.coverage_live_signal, info.getRssi(),
                bandFor(info.getFrequency()), channelText) + "\n"
                + getString(R.string.coverage_status,
                surveyName == null ? getString(R.string.coverage_default_survey) : surveyName,
                measurements.size()));
    }

    private String bandFor(int frequencyMhz) {
        if (frequencyMhz >= 5925) return "6 GHz";
        if (frequencyMhz >= 4900) return "5 GHz";
        if (frequencyMhz >= 2400) return "2,4 GHz";
        return "—";
    }

    private void setDrawingMode(boolean enabled) {
        drawingMode = enabled;
        if (measureModeButton != null) measureModeButton.setChecked(!enabled);
        if (drawModeButton != null) drawModeButton.setChecked(enabled);
        if (mapHintView != null) {
            mapHintView.setText(enabled ? R.string.coverage_draw_hint : R.string.coverage_point_hint);
        }
        if (mapView != null) mapView.invalidate();
    }

    private void undoLastStroke() {
        if (sketchStrokes.isEmpty()) {
            showMessage(getString(R.string.coverage_no_strokes));
            return;
        }
        sketchStrokes.remove(sketchStrokes.size() - 1);
        persistSurvey();
        if (mapView != null) mapView.invalidate();
    }

    private void confirmClearMeasurements() {
        if (measurements.isEmpty()) {
            showMessage(getString(R.string.coverage_no_measurements));
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.coverage_clear_measurements_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.coverage_clear_measurements, (dialog, which) -> {
                    measurements.clear();
                    persistSurvey();
                    if (mapView != null) mapView.invalidate();
                    updateLiveSignal();
                }).show();
    }

    private void confirmClearSketch() {
        if (sketchStrokes.isEmpty()) {
            showMessage(getString(R.string.coverage_no_strokes));
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setMessage(R.string.coverage_clear_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.coverage_clear_sketch, (dialog, which) -> {
                    sketchStrokes.clear();
                    persistSurvey();
                    if (mapView != null) mapView.invalidate();
                }).show();
    }

    private void measureAt(float x, float y) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED && android.os.Build.VERSION.SDK_INT <= 32) {
            pendingX = x;
            pendingY = y;
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION);
            return;
        }
        if (mapView == null) return;
        mapView.setEnabled(false);
        statusView.setText(R.string.coverage_sampling);
        sampleExecutor.execute(() -> {
            List<Integer> values = new ArrayList<>();
            int frequency = -1;
            for (int i = 0; i < 5; i++) {
                WifiInfo info = currentWifiInfo();
                if (info != null && info.getRssi() > -127) {
                    values.add(info.getRssi());
                    frequency = info.getFrequency();
                }
                if (i < 4) {
                    try { Thread.sleep(400); } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
            }
            int rssi = median(values);
            int channel = frequency > 0 ? channelFor(frequency) : -1;
            Measurement item = new Measurement(x, y, rssi, frequency, channel, System.currentTimeMillis());
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                mapView.setEnabled(true);
                if (rssi <= -127) {
                    updateStatus();
                    showMessage(getString(R.string.coverage_no_wifi_sample));
                    return;
                }
                measurements.add(item);
                persistSurvey();
                mapView.invalidate();
                updateStatus();
            });
        });
    }

    private WifiInfo currentWifiInfo() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            Network network = cm == null ? null : cm.getActiveNetwork();
            NetworkCapabilities caps = network == null ? null : cm.getNetworkCapabilities(network);
            if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return null;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
                    && caps.getTransportInfo() instanceof WifiInfo) {
                return (WifiInfo) caps.getTransportInfo();
            }
            android.net.wifi.WifiManager manager = (android.net.wifi.WifiManager)
                    getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            return manager == null ? null : manager.getConnectionInfo();
        } catch (SecurityException error) {
            return null;
        }
    }

    private int median(List<Integer> values) {
        if (values.isEmpty()) return -127;
        values.sort(Integer::compareTo);
        return values.get(values.size() / 2);
    }

    private void showNearbyPoints(List<Integer> indices) {
        CharSequence[] options = new CharSequence[indices.size()];
        for (int i = 0; i < indices.size(); i++) {
            int pointIndex = indices.get(i);
            Measurement item = measurements.get(pointIndex);
            String channel = item.channel > 0 ? Integer.toString(item.channel)
                    : getString(R.string.coverage_channel_unknown_short);
            options[i] = getString(R.string.coverage_cluster_item, pointIndex + 1, item.rssi, channel);
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.coverage_cluster_title)
                .setItems(options, (dialog, which) -> promptDeletePoint(indices.get(which)))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void promptDeletePoint(int index) {
        Measurement item = measurements.get(index);
        String details = getString(R.string.coverage_point_details, index + 1, item.rssi,
                item.frequency, item.channel, DateFormat.getDateTimeInstance().format(new Date(item.time)));
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.coverage_point_title)
                .setMessage(details)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.coverage_delete_point, (dialog, which) -> {
                    measurements.remove(index);
                    persistSurvey();
                    mapView.invalidate();
                    updateLiveSignal();
                }).show();
    }

    private void updateStatus() {
        if (statusView == null) return;
        String name = surveyName == null ? getString(R.string.coverage_default_survey) : surveyName;
        statusView.setText(getString(R.string.coverage_status, name, measurements.size()));
    }

    private void loadPlan() {
        if (mapView == null) return;
        Bitmap bitmap = null;
        if (planUri != null) {
            try (InputStream stream = getContentResolver().openInputStream(android.net.Uri.parse(planUri))) {
                bitmap = BitmapFactory.decodeStream(stream);
            } catch (Exception ignored) { }
        }
        mapView.setPlan(bitmap);
        if (mapHintView != null) {
            mapHintView.setText(drawingMode ? R.string.coverage_draw_hint : R.string.coverage_point_hint);
        }
    }

    private void restoreSurvey() {
        String saved = preferences.getString(DATA, null);
        if (saved == null) {
            surveyName = getString(R.string.coverage_default_survey);
            return;
        }
        try {
            JSONObject data = new JSONObject(saved);
            surveyName = data.optString("name", getString(R.string.coverage_default_survey));
            planUri = data.optString("plan", null);
            JSONArray savedStrokes = data.optJSONArray("strokes");
            if (savedStrokes != null) {
                for (int i = 0; i < savedStrokes.length(); i++) {
                    JSONArray coordinates = savedStrokes.optJSONArray(i);
                    if (coordinates == null) continue;
                    List<PointF> stroke = new ArrayList<>();
                    for (int j = 0; j + 1 < coordinates.length(); j += 2) {
                        stroke.add(new PointF((float) coordinates.optDouble(j),
                                (float) coordinates.optDouble(j + 1)));
                    }
                    if (!stroke.isEmpty()) sketchStrokes.add(stroke);
                }
            }
            JSONArray points = data.optJSONArray("points");
            if (points != null) for (int i = 0; i < points.length(); i++) {
                JSONObject point = points.getJSONObject(i);
                measurements.add(new Measurement((float) point.optDouble("x"), (float) point.optDouble("y"),
                        point.optInt("rssi", -127), point.optInt("frequency", -1),
                        point.optInt("channel", -1), point.optLong("time")));
            }
        } catch (Exception ignored) {
            surveyName = getString(R.string.coverage_default_survey);
            planUri = null;
            measurements.clear();
        }
    }

    private void persistSurvey() {
        try {
            JSONObject data = new JSONObject();
            data.put("name", surveyName);
            data.put("plan", planUri);
            JSONArray savedStrokes = new JSONArray();
            for (List<PointF> stroke : sketchStrokes) {
                JSONArray coordinates = new JSONArray();
                for (PointF point : stroke) {
                    coordinates.put(point.x);
                    coordinates.put(point.y);
                }
                savedStrokes.put(coordinates);
            }
            data.put("strokes", savedStrokes);
            JSONArray points = new JSONArray();
            for (Measurement item : measurements) {
                JSONObject point = new JSONObject();
                point.put("x", item.x);
                point.put("y", item.y);
                point.put("rssi", item.rssi);
                point.put("frequency", item.frequency);
                point.put("channel", item.channel);
                point.put("time", item.time);
                points.put(point);
            }
            preferences.edit().putString(DATA, data.toString()).apply();
        } catch (Exception ignored) { }
    }

    private void showMessage(String message) {
        new MaterialAlertDialogBuilder(this).setMessage(message)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    private int channelFor(int frequencyMhz) {
        if (frequencyMhz == 2484) return 14;
        if (frequencyMhz >= 2412 && frequencyMhz <= 2472) return (frequencyMhz - 2412) / 5 + 1;
        if (frequencyMhz >= 5000 && frequencyMhz < 5925) return (frequencyMhz - 5000) / 5;
        if (frequencyMhz == 5935) return 2;
        if (frequencyMhz >= 5955 && frequencyMhz <= 7115) return (frequencyMhz - 5950) / 5;
        return -1;
    }

    private int resolveThemeColor(int attribute) {
        android.util.TypedValue value = new android.util.TypedValue();
        getTheme().resolveAttribute(attribute, value, true);
        return value.resourceId != 0 ? ContextCompat.getColor(this, value.resourceId) : value.data;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onDestroy() {
        liveHandler.removeCallbacks(liveRefresh);
        sampleExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(@NonNull Bundle outState) {
        if (activeStroke != null && !activeStroke.isEmpty()) {
            sketchStrokes.add(new ArrayList<>(activeStroke));
            activeStroke = null;
            persistSurvey();
        }
        outState.putBoolean("drawing_mode", drawingMode);
        super.onSaveInstanceState(outState);
    }

    private static class Measurement {
        final float x, y;
        final int rssi, frequency, channel;
        final long time;
        Measurement(float x, float y, int rssi, int frequency, int channel, long time) {
            this.x = x; this.y = y; this.rssi = rssi; this.frequency = frequency;
            this.channel = channel; this.time = time;
        }
    }

    private class CoverageMapView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Bitmap plan;
        private final RectF imageRect = new RectF();

        CoverageMapView(Context context) { super(context); setBackgroundColor(Color.WHITE); setClickable(true); }
        void setPlan(Bitmap bitmap) { plan = bitmap; invalidate(); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawColor(Color.rgb(248, 249, 252));
            if (plan != null) {
                imageRect.set(0, 0, getWidth(), getHeight());
                canvas.drawBitmap(plan, null, imageRect, paint);
            } else {
                paint.setColor(Color.rgb(220, 225, 232));
                paint.setStrokeWidth(dp(1));
                int step = dp(32);
                for (int x = 0; x < getWidth(); x += step) canvas.drawLine(x, 0, x, getHeight(), paint);
                for (int y = 0; y < getHeight(); y += step) canvas.drawLine(0, y, getWidth(), y, paint);
                paint.setColor(resolveThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant));
                paint.setTextSize(dp(15));
                canvas.drawText(getString(R.string.coverage_empty_map), dp(16), dp(28), paint);
            }
            drawSketch(canvas);
            int i = 0;
            while (i < measurements.size()) {
                int end = i + 1;
                Measurement first = measurements.get(i);
                float centerX = first.x * getWidth();
                float centerY = first.y * getHeight();
                float radius = dp(24);
                int sumRssi = first.rssi;
                while (end < measurements.size()) {
                    Measurement next = measurements.get(end);
                    float dx = next.x * getWidth() - centerX;
                    float dy = next.y * getHeight() - centerY;
                    if (dx * dx + dy * dy > radius * radius) break;
                    sumRssi += next.rssi;
                    end++;
                }
                int count = end - i;
                paint.setColor(signalColor(sumRssi / count));
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(centerX, centerY, dp(18 + Math.min(10, count * 2)), paint);
                paint.setColor(Color.WHITE);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(dp(12));
                canvas.drawText(count == 1 ? Integer.toString(i + 1) : Integer.toString(count),
                        centerX, centerY + dp(4), paint);
                paint.setTextAlign(Paint.Align.LEFT);
                i = end;
            }
        }

        private float lastTouchX;
        private float lastTouchY;

        private void drawSketch(Canvas canvas) {
            Paint underlay = new Paint(Paint.ANTI_ALIAS_FLAG);
            underlay.setColor(Color.WHITE);
            underlay.setStyle(Paint.Style.STROKE);
            underlay.setStrokeWidth(dp(8));
            underlay.setStrokeCap(Paint.Cap.ROUND);
            underlay.setStrokeJoin(Paint.Join.ROUND);
            Paint wall = new Paint(Paint.ANTI_ALIAS_FLAG);
            wall.setColor(Color.rgb(55, 65, 81));
            wall.setStyle(Paint.Style.STROKE);
            wall.setStrokeWidth(dp(4));
            wall.setStrokeCap(Paint.Cap.ROUND);
            wall.setStrokeJoin(Paint.Join.ROUND);
            for (List<PointF> stroke : sketchStrokes) drawStroke(canvas, stroke, underlay, wall);
            if (activeStroke != null) drawStroke(canvas, activeStroke, underlay, wall);
        }

        private void drawStroke(Canvas canvas, List<PointF> stroke, Paint underlay, Paint wall) {
            if (stroke.isEmpty()) return;
            Path path = new Path();
            PointF first = stroke.get(0);
            path.moveTo(first.x * getWidth(), first.y * getHeight());
            for (int i = 1; i < stroke.size(); i++) {
                PointF point = stroke.get(i);
                path.lineTo(point.x * getWidth(), point.y * getHeight());
            }
            if (stroke.size() == 1) {
                PointF point = stroke.get(0);
                canvas.drawCircle(point.x * getWidth(), point.y * getHeight(), dp(3), wall);
            } else {
                canvas.drawPath(path, underlay);
                canvas.drawPath(path, wall);
            }
        }

        @Override public boolean onTouchEvent(android.view.MotionEvent event) {
            if (getWidth() == 0 || getHeight() == 0) return true;
            float x = Math.max(0f, Math.min(1f, event.getX() / getWidth()));
            float y = Math.max(0f, Math.min(1f, event.getY() / getHeight()));
            if (drawingMode) {
                switch (event.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        activeStroke = new ArrayList<>();
                        activeStroke.add(new PointF(x, y));
                        lastTouchX = event.getX();
                        lastTouchY = event.getY();
                        invalidate();
                        return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        if (activeStroke != null) {
                            float dx = event.getX() - lastTouchX;
                            float dy = event.getY() - lastTouchY;
                            if (dx * dx + dy * dy >= dp(3) * dp(3)) {
                                activeStroke.add(new PointF(x, y));
                                lastTouchX = event.getX();
                                lastTouchY = event.getY();
                                invalidate();
                            }
                        }
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                        if (activeStroke != null) {
                            if (activeStroke.size() == 1) {
                                activeStroke.add(new PointF(x, y));
                            }
                            sketchStrokes.add(activeStroke);
                            activeStroke = null;
                            persistSurvey();
                            invalidate();
                        }
                        performClick();
                        return true;
                    case android.view.MotionEvent.ACTION_CANCEL:
                        activeStroke = null;
                        invalidate();
                        return true;
                    default:
                        return true;
                }
            }
            if (event.getAction() != android.view.MotionEvent.ACTION_UP) return true;
            // MotionEvent is recycled after this method; capture coordinates before showing dialog.
            final float tappedX = x;
            final float tappedY = y;
            List<Integer> nearby = findNearbyPoints(event.getX(), event.getY());
            if (!nearby.isEmpty()) showNearbyPoints(nearby);
            else new MaterialAlertDialogBuilder(WifiCoverageActivity.this)
                    .setTitle(R.string.coverage_measure_here)
                    .setMessage(R.string.coverage_measure_prompt)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.coverage_measure, (dialog, which) -> measureAt(tappedX, tappedY))
                    .show();
            performClick();
            return true;
        }

        private List<Integer> findNearbyPoints(float x, float y) {
            List<Integer> nearby = new ArrayList<>();
            float radius = dp(30);
            for (int i = 0; i < measurements.size(); i++) {
                Measurement item = measurements.get(i);
                float dx = item.x * getWidth() - x, dy = item.y * getHeight() - y;
                if (dx * dx + dy * dy <= radius * radius) nearby.add(i);
            }
            return nearby;
        }

        @Override public boolean performClick() { super.performClick(); return true; }

        private int signalColor(int rssi) {
            if (rssi >= -55) return Color.rgb(46, 160, 67);
            if (rssi >= -67) return Color.rgb(115, 183, 56);
            if (rssi >= -75) return Color.rgb(235, 170, 35);
            return Color.rgb(210, 65, 55);
        }
    }
}
