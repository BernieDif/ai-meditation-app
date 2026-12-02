package com.berniedif.meditation;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import java.util.Locale;

public class MainActivity extends Activity {

    private static final int[] PRESETS = {10, 15, 20, 30, 45};

    private int minutes = 15;
    private TextView timeLabel, statusLabel, phaseLabel;
    private View breathCircle;
    private ObjectAnimator breathAnim;
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context ctx, Intent intent) {
            if (MeditationService.ACTION_TICK.equals(intent.getAction())) {
                long rem = intent.getLongExtra(MeditationService.EXTRA_REMAINING, 0);
                long vrem = intent.getLongExtra(MeditationService.EXTRA_VOICE_REMAINING, -1);
                timeLabel.setText(fmt(rem));
                statusLabel.setText(getString(R.string.session_running));
                phaseLabel.setText(vrem >= 0
                        ? getString(R.string.phase_voice, fmt(vrem))
                        : getString(R.string.phase_music));
            } else if (MeditationService.ACTION_DONE.equals(intent.getAction())) {
                showSetup();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        timeLabel = findViewById(R.id.timeLabel);
        statusLabel = findViewById(R.id.statusLabel);
        phaseLabel = findViewById(R.id.phaseLabel);
        breathCircle = findViewById(R.id.breathCircle);
        View minus = findViewById(R.id.minusBtn);
        View plus = findViewById(R.id.plusBtn);
        View start = findViewById(R.id.startBtn);
        View stop = findViewById(R.id.stopBtn);

        minus.setOnClickListener(v -> stepPreset(false));
        plus.setOnClickListener(v -> stepPreset(true));
        start.setOnClickListener(v -> startSession());
        stop.setOnClickListener(v ->
                startService(new Intent(this, MeditationService.class)
                        .setAction(MeditationService.ACTION_STOP)));

        updateTimeLabel();

        breathAnim = ObjectAnimator.ofFloat(breathCircle, "scaleX", 1f, 1.25f)
                .setDuration(4000);
        breathAnim.setRepeatCount(ValueAnimator.INFINITE);
        breathAnim.setRepeatMode(ValueAnimator.REVERSE);
        breathAnim.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        breathAnim.start();
        ObjectAnimator sy = ObjectAnimator.ofFloat(breathCircle, "scaleY", 1f, 1.25f)
                .setDuration(4000);
        sy.setRepeatCount(ValueAnimator.INFINITE);
        sy.setRepeatMode(ValueAnimator.REVERSE);
        sy.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());
        sy.start();

        if (MeditationService.running) showSession();
        else showSetup();
    }

    private void stepPreset(boolean up) {
        int idx = 0;
        for (int i = 0; i < PRESETS.length; i++) {
            if (PRESETS[i] == minutes) { idx = i; break; }
        }
        idx = Math.max(0, Math.min(PRESETS.length - 1, idx + (up ? 1 : -1)));
        minutes = PRESETS[idx];
        updateTimeLabel();
    }

    private void updateTimeLabel() {
        timeLabel.setText(String.format(Locale.US, "%d:00", minutes));
    }

    private void startSession() {
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
        Intent i = new Intent(this, MeditationService.class)
                .setAction(MeditationService.ACTION_START)
                .putExtra(MeditationService.EXTRA_MINUTES, minutes);
        startForegroundService(i);
        showSession();
    }

    private void showSetup() {
        findViewById(R.id.setupGroup).setVisibility(View.VISIBLE);
        findViewById(R.id.sessionGroup).setVisibility(View.GONE);
        statusLabel.setText(getString(R.string.session_idle));
        updateTimeLabel();
        phaseLabel.setText("");
    }

    private void showSession() {
        findViewById(R.id.setupGroup).setVisibility(View.GONE);
        findViewById(R.id.sessionGroup).setVisibility(View.VISIBLE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        IntentFilter f = new IntentFilter();
        f.addAction(MeditationService.ACTION_TICK);
        f.addAction(MeditationService.ACTION_DONE);
        registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED);
        if (MeditationService.running) showSession();
        else if (findViewById(R.id.sessionGroup).getVisibility() == View.VISIBLE) showSetup();
    }

    @Override
    protected void onPause() {
        super.onPause();
        try { unregisterReceiver(receiver); } catch (IllegalArgumentException ignored) {}
    }

    private static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
    }
}
