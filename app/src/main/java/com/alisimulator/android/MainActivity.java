package com.alisimulator.android;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.graphics.Bitmap;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Firmware inspection is a starting point, not an emulation engine. */
public final class MainActivity extends Activity {
    private static final int PICK_FIRMWARE = 1, PICK_FLAT = 2;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private TextView result;
    private Button choose;
    private ImageView screen;
    private volatile boolean stopEmulation;
    private volatile boolean closed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(32), dp(24), dp(24));
        page.setBackgroundColor(0xff101a21);
        TextView title = text("AliSimulator", 28, 0xffedf7f6);
        page.addView(title);
        TextView label = text("ANDROID PREVIEW · FIRMWARE INSPECTOR", 12, 0xff79d4c6);
        page.addView(label);
        TextView notice = text("Experimental: inspect images or run a flat C3503 maincode binary. Flash-image boot, remote and most devices are not implemented.", 16, 0xffe5c781);
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.setMargins(0, dp(24), 0, dp(20));
        page.addView(notice, spacing);
        choose = new Button(this);
        choose.setText("Choose firmware file");
        choose.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, PICK_FIRMWARE);
        });
        page.addView(choose);
        Button run = new Button(this);
        run.setText("Run flat C3503 binary (experimental)");
        run.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, PICK_FLAT);
        });
        page.addView(run);
        Button stop = new Button(this);
        stop.setText("Stop emulation");
        stop.setOnClickListener(v -> stopEmulation = true);
        page.addView(stop);
        screen = new ImageView(this);
        screen.setAdjustViewBounds(true);
        screen.setScaleType(ImageView.ScaleType.FIT_CENTER);
        page.addView(screen, new LinearLayout.LayoutParams(-1, dp(220)));
        result = text("No firmware selected.", 15, 0xffd3e2e2);
        result.setPadding(0, dp(20), 0, 0);
        result.setTextIsSelectable(true);
        page.addView(result);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(page);
        setContentView(scroll);
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.START);
        return view;
    }
    private int dp(int n) { return (int) (n * getResources().getDisplayMetrics().density + .5f); }

    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        if ((request != PICK_FIRMWARE && request != PICK_FLAT) || code != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        if (request == PICK_FLAT) { startFlat(uri); return; }
        choose.setEnabled(false);
        result.setText("Inspecting firmware…");
        worker.execute(() -> {
            String message;
            try {
                String name = "Selected file";
                try (Cursor cursor = getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) name = cursor.getString(0);
                }
                FirmwareInspector.Report report;
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new java.io.IOException("Provider returned no stream");
                    report = FirmwareInspector.inspect(input);
                }
                StringBuilder details = new StringBuilder();
                details.append("File: ").append(name).append("\nSize: ").append(report.size)
                        .append(" bytes\nSHA-1: ").append(report.sha1).append("\nSHA-256: ").append(report.sha256)
                        .append("\nFormat: ").append(report.format);
                for (String chunk : report.chunks) details.append("\n").append(chunk);
                if (report.warning != null) details.append("\nWarning: ").append(report.warning);
                details.append("\n\nNo firmware execution is available in this preview.");
                message = details.toString();
            } catch (Exception error) {
                message = "Could not read firmware: " + error.getMessage();
            }
            final String display = message;
            if (!closed) runOnUiThread(() -> { if (!closed) { result.setText(display); choose.setEnabled(true); } });
        });
    }
    private void startFlat(Uri uri) {
        stopEmulation = true;
        worker.execute(() -> {
            if (closed) return;
            stopEmulation = false;
            long handle = 0;
            try {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new java.io.IOException("Provider returned no stream");
                    byte[] b = new byte[65536]; int n;
                    while ((n = input.read(b)) != -1) {
                        if (closed || stopEmulation) return;
                        if (n > 8 * 1024 * 1024 - bytes.size()) throw new java.io.IOException("Flat binary exceeds 8 MiB");
                        bytes.write(b, 0, n);
                    }
                }
                byte[] binary = bytes.toByteArray();
                if (binary.length >= 8 && (new String(binary, 0, 7, StandardCharsets.US_ASCII).equals("ALIFW01") ||
                        ((binary[0] & 255) == 0x23 && (binary[1] & 255) == 1 && binary[2] == 0 && binary[3] == 0x10)))
                    throw new java.io.IOException("Select a raw flat maincode binary, not an OTA or .abs image");
                handle = NativeMachine.create(binary);
                StringBuilder log = new StringBuilder();
                long frameAt = 0;
                while (!closed && !stopEmulation) {
                    int error = NativeMachine.run(handle, 200000);
                    byte[] output = NativeMachine.uart(handle);
                    if (output != null) log.append(new String(output, StandardCharsets.ISO_8859_1));
                    if (log.length() > 16000) log.delete(0, log.length() - 16000);
                    long now = android.os.SystemClock.elapsedRealtime();
                    if (now >= frameAt || error != 0) {
                        frameAt = now + 750;
                        int[] pixels = NativeMachine.frame(handle);
                        final String status = "Experimental flat C3503 runner · PC " + String.format("%08X", NativeMachine.pc(handle)) +
                                (error == 0 ? "\n" : "\nCPU stopped, error " + error + "\n") + log;
                        if (pixels != null && !closed) runOnUiThread(() -> {
                            if (!closed) { screen.setImageBitmap(Bitmap.createBitmap(pixels,720,576,Bitmap.Config.ARGB_8888)); result.setText(status); }
                        });
                    }
                    if (error != 0) break;
                }
            } catch (Exception | LinkageError e) {
                String message = "Could not run flat firmware: " + e.getMessage();
                if (!closed) runOnUiThread(() -> { if (!closed) result.setText(message); });
            } finally {
                if (handle != 0) NativeMachine.destroy(handle);
            }
        });
    }
    @Override protected void onPause() {
        super.onPause();
        stopEmulation = true;
    }
    @Override protected void onDestroy() {
        closed = true;
        stopEmulation = true;
        worker.shutdownNow();
        super.onDestroy();
    }
}
