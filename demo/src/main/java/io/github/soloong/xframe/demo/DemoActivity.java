package io.github.soloong.xframe.demo;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import io.github.soloong.xframe.animation.AtlasAnimationDrawable;
import io.github.soloong.xframe.animation.XFrameDrawable;

/**
 * Compare four build modes with the same sixteen frames.
 * Maintained by soloong (时光少年).
 * @see <a href="https://github.com/soloong/XFrameAnimation">XFrameAnimation</a>
 */
public final class DemoActivity extends Activity {
    private final int[] animations = {R.drawable.orbit_lazy, R.drawable.orbit_atlas,
            R.drawable.orbit_both, R.drawable.orbit_auto};
    private final int[] modes = {R.id.lazy, R.id.atlas, R.id.both, R.id.auto};
    private final int[] hints = {R.string.lazy, R.string.atlas, R.string.both, R.string.auto};
    private AtlasAnimationDrawable.Preloader loader;
    private View preview;
    private TextView stats;
    private Button toggle;
    private XFrameDrawable player;
    private int selected;
    private boolean playing = true;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_demo);
        preview = findViewById(R.id.preview);
        stats = findViewById(R.id.stats);
        toggle = findViewById(R.id.toggle);
        loader = new AtlasAnimationDrawable.Preloader(getResources(), this::loaded);
        findViewById(R.id.open_mirror).setOnClickListener(v ->
                startActivity(new Intent(this, MirrorDemoActivity.class)));
        if (state != null) {
            selected = state.getInt("mode");
            playing = state.getBoolean("playing", true);
        }
        for (int i = 0; i < modes.length; i++) {
            final int index = i;
            findViewById(modes[i]).setOnClickListener(v -> {
                selected = index;
                playing = true;
                load();
            });
        }
        toggle.setOnClickListener(v -> {
            if (player == null) {
                playing = true;
                load();
            } else {
                playing = !playing;
                update();
            }
        });
        findViewById(R.id.replay).setOnClickListener(v -> {
            playing = true;
            load();
        });
    }

    @Override protected void onStart() {
        super.onStart();
        load();
    }

    private void load() {
        detach();
        for (int i = 0; i < modes.length; i++) {
            Button button = findViewById(modes[i]);
            button.setSelected(i == selected);
            button.setTextColor(i == selected ? 0xff75f1d1 : 0xffe4eaf8);
        }
        ((TextView) findViewById(R.id.hint)).setText(hints[selected]);
        stats.setText(R.string.loading);
        toggle.setEnabled(false);
        int id = animations[selected];
        XFrameDrawable cached = loader.getOrLoad(id);
        if (cached != null) loaded(id, cached);
    }

    private void loaded(int id, XFrameDrawable template) {
        if (id != animations[selected]) return;
        toggle.setEnabled(true);
        if (template == null) {
            stats.setText(R.string.failed);
            toggle.setText(R.string.play);
            return;
        }
        // A new player keeps pending lazy decodes separate across replays.
        player = (XFrameDrawable) template.getConstantState().newDrawable();
        preview.setBackground(player);
        stats.setText(getString(R.string.stats, player instanceof AtlasAnimationDrawable
                ? "Atlas" : "Lazy", player.getFrameCount(), player.getDuration()));
        update();
    }

    private void update() {
        if (playing) player.start();
        else player.stop();
        toggle.setText(playing ? R.string.stop : R.string.play);
    }

    private void detach() {
        if (player != null) player.stop();
        preview.setBackground(null);
        player = null;
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("mode", selected);
        state.putBoolean("playing", playing);
    }

    @Override protected void onStop() {
        detach();
        loader.clear();
        super.onStop();
    }
}
