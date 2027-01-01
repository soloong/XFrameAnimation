package io.github.soloong.xframe.demo;

import android.app.Activity;
import android.graphics.Matrix;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Switch;
import android.widget.TextView;

import io.github.soloong.xframe.animation.MirrorFrameAnimation;

public final class MirrorDemoActivity extends Activity {
    private MirrorFrameAnimation animation;
    private ImageView preview;
    private View badge;
    private boolean flipBadge;
    private boolean dimBadge;
    private Button toggle;
    private boolean playing = true;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_mirror_demo);
        preview = findViewById(R.id.mirror_preview);
        badge = findViewById(R.id.mirror_badge);
        toggle = findViewById(R.id.toggle);
        if (state != null) {
            playing = state.getBoolean("playing", true);
            flipBadge = state.getBoolean("flipBadge");
            dimBadge = state.getBoolean("dimBadge");
        }
        Switch flip = findViewById(R.id.mirror_flip_badge);
        flip.setChecked(flipBadge);
        flip.setOnCheckedChangeListener((button, checked) -> {
            flipBadge = checked;
            if (animation != null) bindBadge();
        });
        Switch dim = findViewById(R.id.mirror_dim_badge);
        dim.setChecked(dimBadge);
        dim.setOnCheckedChangeListener((button, checked) -> {
            dimBadge = checked;
            updateBadgeAlpha();
        });
        findViewById(R.id.mirror_back).setOnClickListener(view -> finish());
        toggle.setOnClickListener(view -> {
            playing = !playing;
            update();
        });
        findViewById(R.id.replay).setOnClickListener(view -> {
            animation.stop();
            playing = true;
            update();
        });
    }

    @Override protected void onStart() {
        super.onStart();
        // The orbit frames are 256 x 256 pixels. Each wrapper fits its own preview.
        animation = new MirrorFrameAnimation(getResources(), R.drawable.orbit_lazy, true, 256, 256);
        animation.syncDrawable(preview, Matrix.ScaleToFit.CENTER);
        bindBadge();
        updateBadgeAlpha();
        TextView info = findViewById(R.id.mirror_info);
        info.setText(getString(R.string.mirror_info, animation.getNumberOfFrames(), animation.getDuration()));
        update();
    }

    private void bindBadge() {
        animation.syncDrawable(badge, Matrix.ScaleToFit.CENTER, flipBadge);
    }

    private void updateBadgeAlpha() {
        if (badge.getBackground() != null) badge.getBackground().setAlpha(dimBadge ? 150 : 255);
    }

    private void update() {
        if (playing) animation.start();
        else animation.stop();
        toggle.setText(playing ? R.string.stop : R.string.play);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("playing", playing);
        state.putBoolean("flipBadge", flipBadge);
        state.putBoolean("dimBadge", dimBadge);
    }

    @Override protected void onStop() {
        animation.stop();
        animation.unsyncDrawable(preview);
        animation.unsyncDrawable(badge);
        animation = null;
        super.onStop();
    }
}
