package io.github.soloong.xframe.demo;

import android.app.Activity;
import android.graphics.Matrix;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import io.github.soloong.xframe.animation.MirrorFrameAnimation;

public final class MirrorDemoActivity extends Activity {
    private MirrorFrameAnimation animation;
    private View original;
    private View flipped;
    private Button toggle;
    private boolean playing = true;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_mirror_demo);
        original = findViewById(R.id.mirror_original);
        flipped = findViewById(R.id.mirror_flipped);
        toggle = findViewById(R.id.toggle);
        if (state != null) playing = state.getBoolean("playing", true);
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
        animation.syncDrawable(original, Matrix.ScaleToFit.CENTER);
        animation.syncDrawable(flipped, Matrix.ScaleToFit.CENTER, true);
        TextView info = findViewById(R.id.mirror_info);
        info.setText(getString(R.string.mirror_info, animation.getNumberOfFrames(), animation.getDuration()));
        update();
    }

    private void update() {
        if (playing) animation.start();
        else animation.stop();
        toggle.setText(playing ? R.string.stop : R.string.play);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("playing", playing);
    }

    @Override protected void onStop() {
        animation.stop();
        animation.unsyncDrawable(original);
        animation.unsyncDrawable(flipped);
        animation = null;
        super.onStop();
    }
}
