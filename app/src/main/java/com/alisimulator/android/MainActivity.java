package com.alisimulator.android;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class MainActivity extends Activity {
    private static final int PICK_FIRMWARE = 1;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicInteger generation = new AtomicInteger();
    private TextView result;
    private ImageView screen;
    private volatile boolean closed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(24), dp(32), dp(24), dp(24));
        page.setBackgroundColor(0xff101a21);
        page.addView(text("AliSimulator", 28, 0xffedf7f6));
        page.addView(text("EXPERIMENTAL ANDROID SIMULATOR", 12, 0xff79d4c6));
        TextView notice = text("Select an ALi .abs or .bin image. C3503 boot ROM and device emulation are experimental and incomplete; firmware may stall or stop.", 15, 0xffe5c781);
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        spacing.setMargins(0, dp(18), 0, dp(14));
        page.addView(notice, spacing);
        Button choose = new Button(this);
        choose.setText("Choose firmware and run");
        choose.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, PICK_FIRMWARE);
        });
        page.addView(choose);
        Button stop = new Button(this);
        stop.setText("Stop emulation");
        stop.setOnClickListener(v -> { generation.incrementAndGet(); result.setText("Stopped."); });
        page.addView(stop);
        screen = new ImageView(this);
        screen.setAdjustViewBounds(true);
        screen.setScaleType(ImageView.ScaleType.FIT_CENTER);
        page.addView(screen, new LinearLayout.LayoutParams(-1, dp(220)));
        result = text("No firmware selected.", 14, 0xffd3e2e2);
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
        view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setGravity(Gravity.START);
        return view;
    }
    private int dp(int n) { return (int)(n * getResources().getDisplayMetrics().density + .5f); }
    @Override protected void onActivityResult(int request, int code, Intent data) {
        super.onActivityResult(request, code, data);
        if (request == PICK_FIRMWARE && code == RESULT_OK && data != null && data.getData() != null)
            startFirmware(data.getData());
    }
    private boolean active(int token) { return !closed && generation.get() == token; }
    private void startFirmware(Uri uri) {
        final int token = generation.incrementAndGet();
        screen.setImageDrawable(null);
        result.setText("Loading firmware…");
        worker.execute(() -> {
            if (!active(token)) return;
            long handle = 0;
            try {
                FirmwareLoader.Image image;
                try (InputStream input = getContentResolver().openInputStream(uri)) {
                    if (input == null) throw new java.io.IOException("File provider returned no stream");
                    image = FirmwareLoader.load(input);
                }
                if (!active(token)) return;
                handle = NativeMachine.create(image.code, image.flash);
                final String mode = NativeMachine.bootRom(handle) ? "Experimental C3503 boot ROM" : "Direct maincode (bootloader skipped)";
                StringBuilder log = new StringBuilder();
                long frameAt = 0;
                while (active(token)) {
                    int reason = NativeMachine.run(handle, 200000);
                    byte[] output = NativeMachine.uart(handle);
                    if (output != null) log.append(new String(output, StandardCharsets.ISO_8859_1));
                    if (log.length() > 16000) log.delete(0, log.length() - 16000);
                    long now = SystemClock.elapsedRealtime();
                    if (now >= frameAt || reason != 0) {
                        frameAt = now + 750;
                        int[] pixels = NativeMachine.frame(handle);
                        String detail;
                        if (reason == 0) detail = "Executing instructions (boot not verified)";
                        else if (reason == 8) detail = "Firmware requested a watchdog reboot. Bootloader and device emulation are incomplete.";
                        else if (reason == 4) detail = "CPU fault " + NativeMachine.error(handle) + " at address " +
                                String.format(Locale.US, "%08X", NativeMachine.faultAddress(handle)) + ". This firmware may require unimplemented hardware or bootloader support.";
                        else detail = "Emulation stopped (reason " + reason + ").";
                        final String status = image.kind + " · " + mode + "\nPC " + String.format(Locale.US, "%08X", NativeMachine.pc(handle)) + "\n" + detail + "\n" + log;
                        if (active(token)) runOnUiThread(() -> {
                            if (active(token)) {
                                if (pixels != null) screen.setImageBitmap(Bitmap.createBitmap(pixels,720,576,Bitmap.Config.ARGB_8888));
                                result.setText(status);
                            }
                        });
                    }
                    if (reason != 0) break;
                }
            } catch (Exception | LinkageError | OutOfMemoryError e) {
                String message = "Could not load or run firmware: " + e.getMessage();
                if (active(token)) runOnUiThread(() -> { if (active(token)) result.setText(message); });
            } finally {
                if (handle != 0) NativeMachine.destroy(handle);
            }
        });
    }
    @Override protected void onPause() { super.onPause(); generation.incrementAndGet(); }
    @Override protected void onDestroy() {
        closed = true; generation.incrementAndGet(); worker.shutdownNow(); super.onDestroy();
    }
}
