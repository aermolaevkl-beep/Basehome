package com.example.basehome;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.RouteInfo;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.telephony.CellSignalStrength;
import android.telephony.TelephonyManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.button.MaterialButton;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class NetworkDiagnosticsActivity extends AppCompatActivity {
    private final ExecutorService networkExecutor = Executors.newSingleThreadExecutor();
    private ActivityResultLauncher<String[]> wifiPermissionLauncher;
    private ActivityResultLauncher<String> mobilePermissionLauncher;
    private android.app.Dialog activeSpeedDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        wifiPermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                    boolean granted = true;
                    for (Boolean isGranted : result.values()) granted &= Boolean.TRUE.equals(isGranted);
                    if (granted) showWifiInfo();
                    else showResult(getString(R.string.diagnostic_wifi_title),
                            getString(R.string.diagnostic_wifi_permission_denied));
                });
        mobilePermissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    if (granted) analyzeMobileNetwork();
                    else showResult(getString(R.string.diagnostic_mobile_title),
                            getString(R.string.diagnostic_mobile_permission_denied));
                });
        setContentView(createContentView());
    }

    private View createContentView() {
        int padding = dp(20);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurface));

        MaterialToolbar toolbar = new MaterialToolbar(this);
        toolbar.setTitle(R.string.network_diagnostics);
        toolbar.setTitleTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleLarge);
        toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        toolbar.setNavigationContentDescription(android.R.string.cancel);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.setBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurface));
        toolbar.setPadding(0, 0, 0, 0);
        root.addView(toolbar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(56)));
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (view, insets) -> {
            int topInset = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top;
            int bottomInset = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            view.setPadding(view.getPaddingLeft(), topInset, view.getPaddingRight(), bottomInset);
            return insets;
        });

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(padding, dp(8), padding, padding);
        scrollView.addView(content);
        root.addView(scrollView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        addToolCard(content, R.string.diagnostic_wifi_title, R.string.diagnostic_wifi_description,
                this::requestWifiInfo);
        addToolCard(content, R.string.diagnostic_mobile_title, R.string.diagnostic_mobile_description,
                this::analyzeMobileNetwork);
        addToolCard(content, R.string.diagnostic_router_title, R.string.diagnostic_router_description,
                this::checkRouter);
        addToolCard(content, R.string.diagnostic_speed_title, R.string.diagnostic_speed_description,
                this::startSpeedTest);
        addToolCard(content, R.string.diagnostic_route_title, R.string.diagnostic_route_description,
                this::promptRouteCheck);
        addToolCard(content, R.string.diagnostic_dns_title, R.string.diagnostic_dns_description,
                this::promptDnsCheck);
        addToolCard(content, R.string.diagnostic_ports_title, R.string.diagnostic_ports_description,
                this::promptPortCheck);
        addToolCard(content, R.string.diagnostic_coverage_title, R.string.diagnostic_coverage_description,
                this::openWifiCoverage);
        return root;
    }

    private void addToolCard(LinearLayout parent, int titleRes, int descriptionRes, Runnable action) {
        MaterialCardView card = new MaterialCardView(this);
        card.setClickable(true);
        card.setFocusable(true);
        card.setCardBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurfaceContainerLow));
        card.setRadius(dp(20));
        card.setCardElevation(0);
        card.setStrokeWidth(dp(1));
        card.setStrokeColor(resolveThemeColor(com.google.android.material.R.attr.colorOutlineVariant));

        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView icon = new TextView(this);
        icon.setText(toolIcon(titleRes));
        icon.setTextSize(20);
        icon.setTypeface(null, Typeface.BOLD);
        icon.setGravity(Gravity.CENTER);
        icon.setTextColor(resolveThemeColor(com.google.android.material.R.attr.colorPrimary));
        GradientDrawable iconBackground = new GradientDrawable();
        iconBackground.setShape(GradientDrawable.RECTANGLE);
        iconBackground.setCornerRadius(dp(14));
        iconBackground.setColor(resolveThemeColor(com.google.android.material.R.attr.colorSecondaryContainer));
        icon.setBackground(iconBackground);
        row.addView(icon, new LinearLayout.LayoutParams(dp(46), dp(46)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        labelsParams.setMarginStart(dp(14));
        labelsParams.setMarginEnd(dp(8));
        row.addView(labels, labelsParams);

        TextView title = new TextView(this);
        title.setText(titleRes);
        title.setTextSize(16);
        title.setTextColor(resolveThemeColor(android.R.attr.textColorPrimary));
        title.setTypeface(null, Typeface.BOLD);
        labels.addView(title);

        TextView description = new TextView(this);
        description.setText(descriptionRes);
        description.setTextSize(13);
        description.setLineSpacing(dp(1), 1f);
        description.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
        LinearLayout.LayoutParams descriptionParams = new LinearLayout.LayoutParams(-1, -2);
        descriptionParams.topMargin = dp(4);
        labels.addView(description, descriptionParams);

        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextSize(28);
        arrow.setGravity(Gravity.CENTER);
        arrow.setTextColor(resolveThemeColor(com.google.android.material.R.attr.colorPrimary));
        row.addView(arrow, new LinearLayout.LayoutParams(dp(28), dp(44)));

        card.addView(row);
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.bottomMargin = dp(10);
        parent.addView(card, cardParams);
        card.setOnClickListener(v -> action.run());
    }

    private String toolIcon(int titleRes) {
        if (titleRes == R.string.diagnostic_speed_title) return "↗";
        if (titleRes == R.string.diagnostic_wifi_title) return "⌁";
        if (titleRes == R.string.diagnostic_mobile_title) return "▥";
        if (titleRes == R.string.diagnostic_router_title) return "⌂";
        if (titleRes == R.string.diagnostic_route_title) return "⇢";
        if (titleRes == R.string.diagnostic_dns_title) return "D";
        if (titleRes == R.string.diagnostic_ports_title) return "⋯";
        return "◉";
    }

    private void analyzeMobileNetwork() {
        ConnectivityManager connectivityManager =
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        Network activeNetwork = connectivityManager == null ? null : connectivityManager.getActiveNetwork();
        NetworkCapabilities capabilities = activeNetwork == null
                ? null : connectivityManager.getNetworkCapabilities(activeNetwork);
        if (capabilities == null || !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
            showResult(getString(R.string.diagnostic_mobile_title),
                    getString(R.string.diagnostic_mobile_no_cellular));
            return;
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            mobilePermissionLauncher.launch(Manifest.permission.READ_PHONE_STATE);
            return;
        }

        android.app.ProgressDialog progressDialog = new android.app.ProgressDialog(this);
        progressDialog.setTitle(R.string.diagnostic_mobile_title);
        progressDialog.setMessage(getString(R.string.diagnostic_speed_running));
        progressDialog.setCancelable(false);
        progressDialog.show();

        networkExecutor.execute(() -> {
            TelephonyManager telephonyManager = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            String operator = getString(R.string.diagnostic_mobile_operator_unknown);
            String networkType = getString(R.string.diagnostic_mobile_type_unknown);
            String signal = getString(R.string.diagnostic_mobile_signal_unknown);
            try {
                if (telephonyManager != null) {
                    String operatorName = telephonyManager.getNetworkOperatorName();
                    if (operatorName != null && !operatorName.trim().isEmpty()) operator = operatorName;
                    networkType = networkTypeName(telephonyManager.getDataNetworkType());
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        int level = telephonyManager.getSignalStrength() == null
                                ? CellSignalStrength.SIGNAL_STRENGTH_NONE_OR_UNKNOWN
                                : telephonyManager.getSignalStrength().getLevel();
                        signal = level == CellSignalStrength.SIGNAL_STRENGTH_NONE_OR_UNKNOWN
                                ? getString(R.string.diagnostic_mobile_signal_unknown)
                                : getString(R.string.diagnostic_mobile_signal_level, level);
                    }
                }
            } catch (SecurityException ignored) {
                operator = getString(R.string.diagnostic_mobile_operator_unknown);
            } catch (Exception ignored) {
                signal = getString(R.string.diagnostic_mobile_signal_unknown);
            }

            String finalOperator = operator;
            String finalNetworkType = networkType;
            String finalSignal = signal;
            long latency = measureLatency(activeNetwork);
            String internet = getString(R.string.diagnostic_mobile_internet_yes);
            String latencyText = latency < 0 ? getString(R.string.diagnostic_route_ping_unknown)
                    : getString(R.string.diagnostic_speed_ms, latency);
            String result = getString(R.string.diagnostic_mobile_result, finalOperator, finalNetworkType,
                    internet, finalSignal, latencyText);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (progressDialog.isShowing()) progressDialog.dismiss();
                showResult(getString(R.string.diagnostic_mobile_title), result);
            });
        });
    }

    private String networkTypeName(int networkType) {
        switch (networkType) {
            case TelephonyManager.NETWORK_TYPE_GPRS: return "2G (GPRS)";
            case TelephonyManager.NETWORK_TYPE_EDGE: return "2G (EDGE)";
            case TelephonyManager.NETWORK_TYPE_CDMA: return "2G (CDMA)";
            case TelephonyManager.NETWORK_TYPE_1xRTT: return "2G (1xRTT)";
            case TelephonyManager.NETWORK_TYPE_IDEN: return "2G (iDEN)";
            case TelephonyManager.NETWORK_TYPE_UMTS: return "3G (UMTS)";
            case TelephonyManager.NETWORK_TYPE_EVDO_0: return "3G (EVDO)";
            case TelephonyManager.NETWORK_TYPE_EVDO_A: return "3G (EVDO)";
            case TelephonyManager.NETWORK_TYPE_HSDPA: return "3G (HSDPA)";
            case TelephonyManager.NETWORK_TYPE_HSUPA: return "3G (HSUPA)";
            case TelephonyManager.NETWORK_TYPE_HSPA: return "3G (HSPA)";
            case TelephonyManager.NETWORK_TYPE_EVDO_B: return "3G (EVDO)";
            case TelephonyManager.NETWORK_TYPE_EHRPD: return "3G (eHRPD)";
            case TelephonyManager.NETWORK_TYPE_HSPAP: return "3G (HSPA+)";
            case TelephonyManager.NETWORK_TYPE_LTE: return "4G (LTE)";
            case TelephonyManager.NETWORK_TYPE_NR: return "5G (NR)";
            default: return "—";
        }
    }

    private void openWifiCoverage() {
        startActivity(new Intent(this, WifiCoverageActivity.class));
    }

    private void requestWifiInfo() {
        if (Build.VERSION.SDK_INT >= 33) {
            showWifiInfo();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            showWifiInfo();
        } else {
            wifiPermissionLauncher.launch(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_FINE_LOCATION});
        }
    }

    private void showWifiInfo() {
        if (Build.VERSION.SDK_INT <= 32
                && ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            showResult(getString(R.string.diagnostic_wifi_title),
                    getString(R.string.diagnostic_wifi_permission_denied));
            return;
        }

        ConnectivityManager connectivityManager =
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        Network activeNetwork = connectivityManager == null ? null : connectivityManager.getActiveNetwork();
        NetworkCapabilities capabilities = activeNetwork == null
                ? null : connectivityManager.getNetworkCapabilities(activeNetwork);
        boolean wifiConnected = capabilities != null
                && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);

        if (!wifiConnected) {
            showResult(getString(R.string.diagnostic_wifi_title), getString(R.string.diagnostic_wifi_not_connected));
            return;
        }

        try {
            WifiInfo info = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && capabilities.getTransportInfo() instanceof WifiInfo) {
                info = (WifiInfo) capabilities.getTransportInfo();
            }
            if (info == null && wifiManager != null) {
                info = wifiManager.getConnectionInfo();
            }

            String ssid = info == null ? null : info.getSSID();
            if (ssid != null && ssid.length() >= 2 && ssid.startsWith("\"") && ssid.endsWith("\"")) {
                ssid = ssid.substring(1, ssid.length() - 1);
            }
            if (ssid == null || ssid.isEmpty() || "<unknown ssid>".equalsIgnoreCase(ssid)) {
                ssid = getString(R.string.diagnostic_wifi_ssid_hidden);
            }
            int rssi = info == null ? -127 : info.getRssi();
            int frequencyMhz = info == null ? -1 : info.getFrequency();
            String frequency = frequencyMhz > 0
                    ? getString(R.string.diagnostic_wifi_frequency, frequencyMhz, bandFor(frequencyMhz))
                    : getString(R.string.diagnostic_wifi_frequency_unknown);
            String channel = frequencyMhz > 0
                    ? getString(R.string.diagnostic_wifi_channel, channelFor(frequencyMhz))
                    : getString(R.string.diagnostic_wifi_channel_unknown);
            String signal = rssi <= -127 ? getString(R.string.diagnostic_wifi_signal_unknown)
                    : getString(R.string.diagnostic_wifi_signal, rssi, WifiManager.calculateSignalLevel(rssi, 5));
            String gateway = getDefaultGateway(connectivityManager, activeNetwork);
            String gatewayText = gateway == null ? getString(R.string.diagnostic_router_gateway_missing)
                    : getString(R.string.diagnostic_wifi_gateway, gateway);
            String message = getString(R.string.diagnostic_wifi_result, ssid, frequency, channel, signal, gatewayText);
            MaterialAlertDialogBuilder resultDialog = new MaterialAlertDialogBuilder(this)
                    .setTitle(getString(R.string.diagnostic_wifi_title))
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok, null);
            if (gateway != null) {
                resultDialog.setNeutralButton(R.string.diagnostic_wifi_open_router,
                        (dialog, which) -> openRouterSettings(gateway));
            }
            resultDialog.show();
        } catch (SecurityException error) {
            showResult(getString(R.string.diagnostic_wifi_title),
                    getString(R.string.diagnostic_wifi_permission_denied));
        }
    }

    private int channelFor(int frequencyMhz) {
        if (frequencyMhz == 2484) return 14;
        if (frequencyMhz >= 2412 && frequencyMhz <= 2472) return (frequencyMhz - 2412) / 5 + 1;
        if (frequencyMhz >= 5000 && frequencyMhz < 5925) return (frequencyMhz - 5000) / 5;
        if (frequencyMhz == 5935) return 2;
        if (frequencyMhz >= 5955 && frequencyMhz <= 7115) return (frequencyMhz - 5950) / 5;
        return -1;
    }

    private String getDefaultGateway(ConnectivityManager connectivityManager, Network network) {
        String ipv6Fallback = null;
        if (connectivityManager != null && network != null) {
            LinkProperties properties = connectivityManager.getLinkProperties(network);
            if (properties != null) {
                for (RouteInfo route : properties.getRoutes()) {
                    if (!route.isDefaultRoute() || route.getGateway() == null) continue;
                    java.net.InetAddress gateway = route.getGateway();
                    if (gateway.getAddress().length == 4) return gateway.getHostAddress();
                    if (ipv6Fallback == null) ipv6Fallback = gateway.getHostAddress();
                }
            }
        }

        WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wifiManager != null) {
            try {
                int ipv4Gateway = wifiManager.getDhcpInfo().gateway;
                if (ipv4Gateway != 0) return formatIpv4(ipv4Gateway);
            } catch (SecurityException ignored) {
                // Keep IPv6 gateway as fallback if the IPv4 DHCP details are unavailable.
            }
        }
        return ipv6Fallback;
    }

    private void openRouterSettings(String address) {
        try {
            String urlAddress = address.contains(":") && !address.startsWith("[")
                    ? "[" + address + "]" : address;
            Intent intent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("http://" + urlAddress));
            startActivity(intent);
        } catch (Exception error) {
            showResult(getString(R.string.diagnostic_wifi_title),
                    getString(R.string.diagnostic_wifi_router_open_failed, address));
        }
    }

    private String bandFor(int frequencyMhz) {
        if (frequencyMhz >= 5925) return "6 GHz";
        if (frequencyMhz >= 4900) return "5 GHz";
        return "2,4 GHz";
    }

    private void checkRouter() {
        try {
            WifiManager wifiManager = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager == null || !wifiManager.isWifiEnabled()) {
                showResult(getString(R.string.diagnostic_router_title), getString(R.string.diagnostic_wifi_disabled));
                return;
            }

            final int gateway = wifiManager.getDhcpInfo().gateway;
            if (gateway == 0) {
                showResult(getString(R.string.diagnostic_router_title),
                        getString(R.string.diagnostic_router_gateway_missing));
                return;
            }
            final String address = formatIpv4(gateway);
            android.app.ProgressDialog progressDialog = new android.app.ProgressDialog(this);
            progressDialog.setTitle(R.string.diagnostic_router_title);
            progressDialog.setMessage(getString(R.string.diagnostic_checking_address, address));
            progressDialog.setIndeterminate(true);
            progressDialog.setCancelable(false);
            progressDialog.show();

            networkExecutor.execute(() -> {
                long elapsed = -1;
                boolean tcpResponded = false;
                int respondingPort = -1;
                int[] commonRouterPorts = {80, 443, 53};
                for (int port : commonRouterPorts) {
                    try (Socket socket = new Socket()) {
                        long start = android.os.SystemClock.elapsedRealtime();
                        socket.connect(new InetSocketAddress(address, port), 1200);
                        elapsed = android.os.SystemClock.elapsedRealtime() - start;
                        tcpResponded = true;
                        respondingPort = port;
                        break;
                    } catch (Exception ignored) {
                        // A closed TCP port does not prove the router is offline.
                    }
                }

                final long timeMs = elapsed;
                final int port = respondingPort;
                final boolean isTcpResponded = tcpResponded;
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (progressDialog.isShowing()) progressDialog.dismiss();
                    String result = isTcpResponded
                            ? getString(R.string.diagnostic_router_tcp_reachable, address, port, timeMs)
                            : getString(R.string.diagnostic_router_tcp_unconfirmed, address);
                    showResult(getString(R.string.diagnostic_router_title), result);
                });
            });
        } catch (SecurityException error) {
            showResult(getString(R.string.diagnostic_router_title),
                    getString(R.string.diagnostic_wifi_permission_denied));
        }
    }

    private void promptDnsCheck() {
        EditText input = createInput(R.string.diagnostic_dns_hint, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.diagnostic_dns_title)
                .setMessage(R.string.diagnostic_dns_prompt)
                .setView(wrapInput(input))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.diagnostic_check, (dialog, which) -> runDnsCheck(input.getText().toString().trim()))
                .show();
    }

    private void runDnsCheck(String host) {
        if (host.isEmpty() || host.contains(" ")) {
            showResult(getString(R.string.diagnostic_dns_title), getString(R.string.diagnostic_invalid_host));
            return;
        }
        android.app.ProgressDialog progressDialog = new android.app.ProgressDialog(this);
        progressDialog.setTitle(R.string.diagnostic_dns_title);
        progressDialog.setMessage(getString(R.string.diagnostic_checking));
        progressDialog.setCancelable(false);
        progressDialog.show();
        networkExecutor.execute(() -> {
            String result;
            try {
                InetAddress[] addresses = InetAddress.getAllByName(host);
                StringBuilder resolved = new StringBuilder();
                for (InetAddress address : addresses) {
                    if (resolved.length() > 0) resolved.append('\n');
                    resolved.append(address.getHostAddress());
                }
                result = getString(R.string.diagnostic_dns_success, host, resolved.toString());
            } catch (Exception error) {
                result = getString(R.string.diagnostic_dns_failed, host,
                        error.getLocalizedMessage() == null ? error.getClass().getSimpleName() : error.getLocalizedMessage());
            }
            final String message = result;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (progressDialog.isShowing()) progressDialog.dismiss();
                showResult(getString(R.string.diagnostic_dns_title), message);
            });
        });
    }

    private void promptRouteCheck() {
        EditText input = createInput(R.string.diagnostic_host_hint, InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_URI);
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.diagnostic_route_title)
                .setMessage(R.string.diagnostic_route_prompt)
                .setView(wrapInput(input))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.diagnostic_check,
                        (dialog, which) -> runRouteCheck(input.getText().toString().trim()))
                .show();
    }

    private void runRouteCheck(String host) {
        if (host.isEmpty() || host.contains(" ")) {
            showResult(getString(R.string.diagnostic_route_title), getString(R.string.diagnostic_invalid_host));
            return;
        }
        android.app.ProgressDialog progressDialog = new android.app.ProgressDialog(this);
        progressDialog.setTitle(R.string.diagnostic_route_title);
        progressDialog.setMessage(getString(R.string.diagnostic_route_running));
        progressDialog.setCancelable(false);
        progressDialog.show();
        networkExecutor.execute(() -> {
            String result;
            try {
                InetAddress target = InetAddress.getByName(host);
                long pingMs = measureIcmpLatency(target);
                String route = traceRoute(target);
                result = getString(R.string.diagnostic_route_result, host,
                        pingMs < 0 ? getString(R.string.diagnostic_route_ping_unknown)
                                : getString(R.string.diagnostic_speed_ms, pingMs), route);
            } catch (Exception error) {
                String detail = error.getLocalizedMessage() == null
                        ? error.getClass().getSimpleName() : error.getLocalizedMessage();
                result = getString(R.string.diagnostic_route_unavailable, detail);
            }
            final String finalResult = result;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (progressDialog.isShowing()) progressDialog.dismiss();
                showResult(getString(R.string.diagnostic_route_title), finalResult);
            });
        });
    }

    private long measureIcmpLatency(InetAddress target) {
        long bestMs = Long.MAX_VALUE;
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                long start = android.os.SystemClock.elapsedRealtime();
                boolean reachable = target.isReachable(1500);
                long elapsed = android.os.SystemClock.elapsedRealtime() - start;
                if (reachable) bestMs = Math.min(bestMs, elapsed);
            } catch (Exception ignored) {
                return -1;
            }
        }
        return bestMs == Long.MAX_VALUE ? -1 : bestMs;
    }

    private String traceRoute(InetAddress target) {
        StringBuilder route = new StringBuilder();
        String targetAddress = target.getHostAddress();
        Pattern fromPattern = Pattern.compile("(?i)(?:from|\u043e\u0442)\\s+([0-9a-fA-F:.]+)");
        Pattern timePattern = Pattern.compile("time[=<]([0-9.]+)\\s*ms");

        for (int ttl = 1; ttl <= 12; ttl++) {
            Process process = null;
            try {
                process = new ProcessBuilder("ping", "-c", "1", "-W", "1", "-t",
                        Integer.toString(ttl), targetAddress).redirectErrorStream(true).start();
                StringBuilder output = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) output.append(line).append('\n');
                }
                process.waitFor();

                Matcher fromMatcher = fromPattern.matcher(output);
                Matcher timeMatcher = timePattern.matcher(output);
                String hopAddress = fromMatcher.find() ? fromMatcher.group(1) : null;
                int elapsedMs = timeMatcher.find() ? Math.round(Float.parseFloat(timeMatcher.group(1))) : -1;
                if (route.length() > 0) route.append("\n");
                if (hopAddress == null) {
                    route.append(getString(R.string.diagnostic_route_hop_timeout, ttl));
                } else {
                    route.append(getString(R.string.diagnostic_route_hop, ttl, hopAddress,
                            elapsedMs < 0 ? getString(R.string.diagnostic_route_ping_unknown)
                                    : getString(R.string.diagnostic_speed_ms, elapsedMs)));
                    if (hopAddress.equalsIgnoreCase(targetAddress)) break;
                }
            } catch (Exception error) {
                if (route.length() > 0) route.append("\n");
                route.append(getString(R.string.diagnostic_route_hop_timeout, ttl));
            } finally {
                if (process != null) process.destroy();
            }
        }
        return route.length() == 0
                ? getString(R.string.diagnostic_route_unavailable, targetAddress)
                : route.toString();
    }

    private void promptPortCheck() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        EditText host = createInput(R.string.diagnostic_host_hint,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        EditText port = createInput(R.string.diagnostic_port_hint, InputType.TYPE_CLASS_NUMBER);
        form.addView(host);
        LinearLayout.LayoutParams portParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        portParams.topMargin = dp(10);
        form.addView(port, portParams);

        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.diagnostic_ports_title)
                .setMessage(R.string.diagnostic_ports_prompt)
                .setView(wrapInput(form))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.diagnostic_check, (dialog, which) ->
                        runPortCheck(host.getText().toString().trim(), port.getText().toString().trim()))
                .show();
    }

    private void runPortCheck(String host, String portText) {
        int port;
        try {
            port = Integer.parseInt(portText);
            if (host.isEmpty() || host.contains(" ") || port < 1 || port > 65535) throw new IllegalArgumentException();
        } catch (Exception error) {
            showResult(getString(R.string.diagnostic_ports_title), getString(R.string.diagnostic_invalid_host_port));
            return;
        }
        final int targetPort = port;
        android.app.ProgressDialog progressDialog = new android.app.ProgressDialog(this);
        progressDialog.setTitle(R.string.diagnostic_ports_title);
        progressDialog.setMessage(getString(R.string.diagnostic_checking));
        progressDialog.setCancelable(false);
        progressDialog.show();
        networkExecutor.execute(() -> {
            long elapsed = -1;
            boolean connected = false;
            try (Socket socket = new Socket()) {
                long start = android.os.SystemClock.elapsedRealtime();
                socket.connect(new InetSocketAddress(host, targetPort), 3000);
                elapsed = android.os.SystemClock.elapsedRealtime() - start;
                connected = true;
            } catch (Exception ignored) {
            }
            final long timeMs = elapsed;
            final boolean isConnected = connected;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (progressDialog.isShowing()) progressDialog.dismiss();
                String message = isConnected
                        ? getString(R.string.diagnostic_port_open, host, targetPort, timeMs)
                        : getString(R.string.diagnostic_port_closed, host, targetPort);
                showResult(getString(R.string.diagnostic_ports_title), message);
            });
        });
    }

    private static final int SPEED_TEST_DOWNLOAD_BYTES = 50_000_000;
    private static final int SPEED_TEST_UPLOAD_BYTES = 10 * 1024 * 1024;
    private static final String SPEED_TEST_DOWNLOAD_URL = "https://speed.cloudflare.com/__down?bytes=" + SPEED_TEST_DOWNLOAD_BYTES;
    private static final String SPEED_TEST_UPLOAD_URL = "https://speed.cloudflare.com/__up";
    private static final int SPEED_TEST_TIMEOUT_MS = 15000;

    private void startSpeedTest() {
        ConnectivityManager connectivityManager =
                (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        Network activeNetwork = connectivityManager == null ? null : connectivityManager.getActiveNetwork();
        NetworkCapabilities capabilities = activeNetwork == null || connectivityManager == null
                ? null : connectivityManager.getNetworkCapabilities(activeNetwork);
        if (capabilities == null || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
            showResult(getString(R.string.diagnostic_speed_title),
                    getString(R.string.diagnostic_speed_no_internet));
            return;
        }

        SpeedTestDialog speedDialog = new SpeedTestDialog();
        activeSpeedDialog = speedDialog;
        speedDialog.show();
        networkExecutor.execute(() -> {
            PingStats ping = measurePingStats(activeNetwork, (completed, total) ->
                    runOnUiThread(() -> speedDialog.setProgress(Math.round(completed * 20f / total))));
            runOnUiThread(() -> speedDialog.setPing(ping));
            runOnUiThread(() -> speedDialog.setStage(R.string.diagnostic_speed_stage_download));
            SpeedResult download = measureDownload(activeNetwork,
                    (mbps, fraction) -> runOnUiThread(() -> {
                        speedDialog.addSample(mbps, false);
                        speedDialog.setProgress(20 + Math.round(fraction * 50));
                    }));
            runOnUiThread(() -> speedDialog.setStage(R.string.diagnostic_speed_stage_upload));
            SpeedResult upload = measureUpload(activeNetwork,
                    (mbps, fraction) -> runOnUiThread(() -> {
                        speedDialog.addSample(mbps, true);
                        speedDialog.setProgress(70 + Math.round(fraction * 30));
                    }));
            final String result = getString(R.string.diagnostic_speed_result,
                    ping.averageMs < 0 ? getString(R.string.diagnostic_speed_unknown)
                            : getString(R.string.diagnostic_speed_ms, ping.averageMs),
                    download.formatted, upload.formatted, ping.jitterMs < 0
                            ? getString(R.string.diagnostic_speed_unknown)
                            : getString(R.string.diagnostic_speed_ms, ping.jitterMs));
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                speedDialog.finish(result);
                activeSpeedDialog = null;
            });
        });
    }

    private long measureLatency(Network network) {
        long bestMs = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            HttpURLConnection connection = null;
            try {
                long start = android.os.SystemClock.elapsedRealtime();
                URL url = new URL("https://speed.cloudflare.com/__down?bytes=0");
                connection = (HttpURLConnection) network.openConnection(url);
                connection.setConnectTimeout(4000);
                connection.setReadTimeout(4000);
                connection.setRequestMethod("GET");
                connection.connect();
                connection.getResponseCode();
                bestMs = Math.min(bestMs, android.os.SystemClock.elapsedRealtime() - start);
            } catch (Exception ignored) {
                return -1;
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        return bestMs == Long.MAX_VALUE ? -1 : bestMs;
    }

    private static class PingStats {
        final long averageMs;
        final long jitterMs;
        PingStats(long averageMs, long jitterMs) { this.averageMs = averageMs; this.jitterMs = jitterMs; }
    }

    private interface PingProgressListener { void onProgress(int completed, int total); }

    private PingStats measurePingStats(Network network, PingProgressListener progressListener) {
        long total = 0;
        long previous = -1;
        long jitterTotal = 0;
        int successes = 0;
        int jitterSamples = 0;
        for (int i = 0; i < 8; i++) {
            long sample = measureSingleLatency(network);
            progressListener.onProgress(i + 1, 8);
            if (sample >= 0) {
                total += sample;
                successes++;
                if (previous >= 0) {
                    jitterTotal += Math.abs(sample - previous);
                    jitterSamples++;
                }
                previous = sample;
            }
            if (i < 7) {
                try { Thread.sleep(180); } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
        return new PingStats(successes == 0 ? -1 : Math.round((double) total / successes),
                jitterSamples == 0 ? -1 : Math.round((double) jitterTotal / jitterSamples));
    }

    private long measureSingleLatency(Network network) {
        HttpURLConnection connection = null;
        try {
            long start = android.os.SystemClock.elapsedRealtime();
            connection = (HttpURLConnection) network.openConnection(
                    new URL("https://speed.cloudflare.com/__down?bytes=0"));
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Cache-Control", "no-cache");
            connection.connect();
            connection.getResponseCode();
            return android.os.SystemClock.elapsedRealtime() - start;
        } catch (Exception ignored) {
            return -1;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private interface SpeedSampleListener { void onSample(double mbps, float progress); }

    private static class SpeedResult {
        final double mbps;
        final String formatted;
        SpeedResult(double mbps, String formatted) { this.mbps = mbps; this.formatted = formatted; }
    }

    private SpeedResult measureDownload(Network network, SpeedSampleListener listener) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL(SPEED_TEST_DOWNLOAD_URL);
            connection = (HttpURLConnection) network.openConnection(url);
            connection.setConnectTimeout(SPEED_TEST_TIMEOUT_MS);
            connection.setReadTimeout(SPEED_TEST_TIMEOUT_MS);
            connection.setRequestProperty("Cache-Control", "no-cache");
            long start = android.os.SystemClock.elapsedRealtimeNanos();
            long windowStart = start;
            long windowBytes = 0;
            long bytes = 0;
            byte[] buffer = new byte[64 * 1024];
            try (InputStream input = connection.getInputStream()) {
                int count;
                while ((count = input.read(buffer)) != -1) {
                    long now = android.os.SystemClock.elapsedRealtimeNanos();
                    bytes += count;
                    windowBytes += count;
                    long elapsedMs = (now - start) / 1_000_000;
                    if (now - windowStart >= 300_000_000L) {
                        listener.onSample(windowBytes * 8.0 / Math.max(1, now - windowStart) * 1000.0,
                                Math.min(1f, (float) bytes / SPEED_TEST_DOWNLOAD_BYTES));
                        windowStart = now;
                        windowBytes = 0;
                    }
                    if (elapsedMs >= SPEED_TEST_TIMEOUT_MS) break;
                }
            }
            long elapsedNs = Math.max(1, android.os.SystemClock.elapsedRealtimeNanos() - start);
            double mbps = bytes * 8.0 / elapsedNs * 1000.0;
            listener.onSample(mbps, Math.min(1f, bytes / (25f * 1024f * 1024f)));
            return new SpeedResult(mbps, getString(R.string.diagnostic_speed_mbps, mbps));
        } catch (Exception error) {
            return new SpeedResult(-1, getString(R.string.diagnostic_speed_failed));
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private SpeedResult measureUpload(Network network, SpeedSampleListener listener) {
        HttpURLConnection connection = null;
        try {
            byte[] payload = new byte[SPEED_TEST_UPLOAD_BYTES];
            new java.security.SecureRandom().nextBytes(payload);
            URL url = new URL(SPEED_TEST_UPLOAD_URL);
            connection = (HttpURLConnection) network.openConnection(url);
            connection.setConnectTimeout(SPEED_TEST_TIMEOUT_MS);
            connection.setReadTimeout(SPEED_TEST_TIMEOUT_MS);
            connection.setRequestMethod("POST");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(payload.length);
            connection.setRequestProperty("Content-Type", "application/octet-stream");
            long start = android.os.SystemClock.elapsedRealtimeNanos();
            long windowStart = start;
            long sentBytes = 0;
            long sampledBytes = 0;
            try (OutputStream output = connection.getOutputStream()) {
                while (sentBytes < payload.length) {
                    int count = (int) Math.min(64 * 1024, payload.length - sentBytes);
                    output.write(payload, (int) sentBytes, count);
                    sentBytes += count;
                    sampledBytes += count;
                    long now = android.os.SystemClock.elapsedRealtimeNanos();
                    if (now - windowStart >= 300_000_000L) {
                        listener.onSample(sampledBytes * 8.0 / Math.max(1, now - windowStart) * 1000.0,
                                Math.min(1f, (float) sentBytes / payload.length));
                        windowStart = now;
                        sampledBytes = 0;
                    }
                }
                output.flush();
            }
            int responseCode = connection.getResponseCode();
            long elapsedNs = Math.max(1, android.os.SystemClock.elapsedRealtimeNanos() - start);
            if (responseCode < 200 || responseCode >= 300) {
                return new SpeedResult(-1, getString(R.string.diagnostic_speed_failed));
            }
            double mbps = sentBytes * 8.0 / elapsedNs * 1000.0;
            listener.onSample(mbps, 1f);
            return new SpeedResult(mbps, getString(R.string.diagnostic_speed_mbps, mbps));
        } catch (Exception error) {
            return new SpeedResult(-1, getString(R.string.diagnostic_speed_failed));
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private class SpeedTestDialog extends android.app.Dialog {
        private final TextView stageView;
        private final TextView speedView;
        private final TextView pingView;
        private final SpeedGraphView graphView;
        private final ProgressBar progressBar;
        private final MaterialButton doneButton;

        SpeedTestDialog() {
            super(NetworkDiagnosticsActivity.this);
            LinearLayout panel = new LinearLayout(NetworkDiagnosticsActivity.this);
            panel.setOrientation(LinearLayout.VERTICAL);
            panel.setPadding(dp(24), dp(20), dp(24), dp(20));
            panel.setBackgroundColor(resolveThemeColor(com.google.android.material.R.attr.colorSurface));

            TextView title = new TextView(NetworkDiagnosticsActivity.this);
            title.setText(R.string.diagnostic_speed_title);
            title.setTextSize(20);
            title.setTypeface(null, Typeface.BOLD);
            title.setTextColor(resolveThemeColor(android.R.attr.textColorPrimary));
            panel.addView(title);

            stageView = new TextView(NetworkDiagnosticsActivity.this);
            stageView.setText(R.string.diagnostic_speed_stage_ping);
            stageView.setTextSize(14);
            stageView.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
            LinearLayout.LayoutParams stageParams = new LinearLayout.LayoutParams(-1, -2);
            stageParams.topMargin = dp(6);
            panel.addView(stageView, stageParams);

            TextView currentLabel = new TextView(NetworkDiagnosticsActivity.this);
            currentLabel.setText(R.string.diagnostic_speed_current);
            currentLabel.setTextSize(13);
            currentLabel.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(-1, -2);
            labelParams.topMargin = dp(18);
            panel.addView(currentLabel, labelParams);

            speedView = new TextView(NetworkDiagnosticsActivity.this);
            speedView.setText(getString(R.string.diagnostic_speed_live_value, 0.0));
            speedView.setTextSize(34);
            speedView.setTypeface(null, Typeface.BOLD);
            speedView.setTextColor(resolveThemeColor(com.google.android.material.R.attr.colorPrimary));
            panel.addView(speedView);

            pingView = new TextView(NetworkDiagnosticsActivity.this);
            pingView.setText(R.string.diagnostic_speed_ping_pending);
            pingView.setTextSize(13);
            pingView.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
            LinearLayout.LayoutParams pingParams = new LinearLayout.LayoutParams(-1, -2);
            pingParams.topMargin = dp(4);
            panel.addView(pingView, pingParams);

            TextView graphLabel = new TextView(NetworkDiagnosticsActivity.this);
            graphLabel.setText(R.string.diagnostic_speed_graph_label);
            graphLabel.setTextSize(13);
            graphLabel.setTextColor(resolveThemeColor(android.R.attr.textColorSecondary));
            LinearLayout.LayoutParams graphLabelParams = new LinearLayout.LayoutParams(-1, -2);
            graphLabelParams.topMargin = dp(14);
            panel.addView(graphLabel, graphLabelParams);

            graphView = new SpeedGraphView(NetworkDiagnosticsActivity.this);
            LinearLayout.LayoutParams graphParams = new LinearLayout.LayoutParams(-1, dp(160));
            graphParams.topMargin = dp(6);
            panel.addView(graphView, graphParams);

            progressBar = new ProgressBar(NetworkDiagnosticsActivity.this, null,
                    android.R.attr.progressBarStyleHorizontal);
            progressBar.setMax(100);
            progressBar.setIndeterminate(false);
            progressBar.setProgress(0);
            LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(-1, dp(4));
            progressParams.topMargin = dp(16);
            panel.addView(progressBar, progressParams);

            doneButton = new MaterialButton(NetworkDiagnosticsActivity.this);
            doneButton.setText(android.R.string.cancel);
            doneButton.setOnClickListener(v -> dismiss());
            doneButton.setVisibility(View.GONE);
            LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-1, -2);
            buttonParams.topMargin = dp(12);
            panel.addView(doneButton, buttonParams);
            setContentView(panel);
            setTitle(R.string.diagnostic_speed_title);
            setCancelable(false);
            setCanceledOnTouchOutside(false);
        }

        void setStage(int stageRes) {
            if (isShowing()) stageView.setText(stageRes);
        }

        void setProgress(int progress) {
            if (isShowing()) progressBar.setProgress(Math.max(0, Math.min(100, progress)));
        }

        void setPing(PingStats ping) {
            if (!isShowing()) return;
            String pingText = ping.averageMs < 0 ? getString(R.string.diagnostic_speed_unknown)
                    : getString(R.string.diagnostic_speed_ms, ping.averageMs);
            String jitterText = ping.jitterMs < 0 ? getString(R.string.diagnostic_speed_unknown)
                    : getString(R.string.diagnostic_speed_ms, ping.jitterMs);
            pingView.setText(getString(R.string.diagnostic_speed_ping_live, pingText, jitterText));
        }

        void addSample(double mbps, boolean upload) {
            if (!isShowing()) return;
            speedView.setText(getString(R.string.diagnostic_speed_live_value, mbps));
            graphView.addSample((float) mbps, upload);
        }

        void finish(String result) {
            if (!isShowing()) return;
            progressBar.setProgress(100);
            progressBar.setVisibility(View.GONE);
            stageView.setText(result);
            speedView.setVisibility(View.GONE);
            pingView.setVisibility(View.GONE);
            graphView.showDownloadResult();
            doneButton.setVisibility(View.VISIBLE);
            doneButton.setText(android.R.string.ok);
            doneButton.setOnClickListener(v -> dismiss());
            setCancelable(true);
        }
    }

    private class SpeedGraphView extends View {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final java.util.ArrayList<Float> downloadSamples = new java.util.ArrayList<>();
        private final java.util.ArrayList<Float> uploadSamples = new java.util.ArrayList<>();
        private boolean showingUpload;
        private float maxSpeed = 10f;
        private final android.graphics.Path graphPath = new android.graphics.Path();

        SpeedGraphView(Context context) { super(context); }

        void addSample(float speed, boolean upload) {
            showingUpload = upload;
            java.util.ArrayList<Float> samples = upload ? uploadSamples : downloadSamples;
            samples.add(Math.max(0f, speed));
            if (samples.size() > 40) samples.remove(0);
            maxSpeed = Math.max(10f, speed * 1.15f);
            invalidate();
        }

        void showDownloadResult() {
            showingUpload = false;
            invalidate();
        }

        @Override protected void onDraw(@androidx.annotation.NonNull android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            float left = dp(8), right = getWidth() - dp(8), top = dp(8), bottom = getHeight() - dp(8);
            paint.setColor(resolveThemeColor(com.google.android.material.R.attr.colorOutlineVariant));
            paint.setStrokeWidth(dp(1));
            for (int row = 0; row <= 4; row++) {
                float y = top + (bottom - top) * row / 4f;
                canvas.drawLine(left, y, right, y, paint);
            }
            java.util.ArrayList<Float> samples = showingUpload ? uploadSamples : downloadSamples;
            if (samples.isEmpty()) return;
            paint.setColor(resolveThemeColor(com.google.android.material.R.attr.colorPrimary));
            paint.setStrokeWidth(dp(3));
            paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            paint.setStyle(android.graphics.Paint.Style.STROKE);
            graphPath.reset();
            for (int i = 0; i < samples.size(); i++) {
                float x = samples.size() == 1 ? (left + right) / 2f
                        : left + (right - left) * i / (samples.size() - 1f);
                float y = bottom - (bottom - top) * Math.min(1f, samples.get(i) / maxSpeed);
                if (i == 0) graphPath.moveTo(x, y); else graphPath.lineTo(x, y);
            }
            canvas.drawPath(graphPath, paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);
        }
    }

    private EditText createInput(int hintRes, int inputType) {
        EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setInputType(inputType);
        input.setHint(hintRes);
        return input;
    }

    private View wrapInput(View input) {
        LinearLayout wrapper = new LinearLayout(this);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(24), dp(4), dp(24), 0);
        wrapper.addView(input);
        return wrapper;
    }

    private String formatIpv4(int ip) {
        return String.format(Locale.US, "%d.%d.%d.%d", ip & 0xff, (ip >> 8) & 0xff,
                (ip >> 16) & 0xff, (ip >> 24) & 0xff);
    }

    private void showPlannedFeatureDialog(int titleRes) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(titleRes)
                .setMessage(R.string.diagnostic_planned_message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void showResult(String title, String message) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private int resolveThemeColor(int attribute) {
        android.util.TypedValue value = new android.util.TypedValue();
        getTheme().resolveAttribute(attribute, value, true);
        if (value.resourceId != 0) {
            return ContextCompat.getColor(this, value.resourceId);
        }
        return value.data;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        if (activeSpeedDialog != null && activeSpeedDialog.isShowing()) activeSpeedDialog.dismiss();
        networkExecutor.shutdownNow();
        super.onDestroy();
    }
}
