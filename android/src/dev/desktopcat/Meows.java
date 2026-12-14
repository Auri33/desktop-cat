package dev.desktopcat;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class Meows {
    private static final long LONGEST_CLIP_MS = 1600;
    private static final Random random = new Random();
    private static final List<Integer> ready = new ArrayList<>();
    private static SoundPool pool;
    private static int previousSample;
    private static int stream;
    private static long playedAt = -LONGEST_CLIP_MS;
    private static boolean pendingTap;

    private Meows() {}

    static void prepare(Context context) {
        if (pool != null) return;
        AudioAttributes audio = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
        pool = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(audio).build();
        pool.setOnLoadCompleteListener((soundPool,sample,status) -> {
            if (status != 0) return;
            ready.add(sample);
            if (pendingTap) {
                pendingTap = false;
                play(true);
            }
        });
        for (int i=1; i<=4; i++) {
            try (AssetFileDescriptor wav = context.getAssets().openFd("meow/meow-"+i+".wav")) {
                pool.load(wav,1);
            } catch (IOException ignored) {
                // Leave unavailable samples out of the rotation.
            }
        }
    }

    static void tap(Context context) {
        if (!CatView.prefs(context).getBoolean("meow_click",true)) return;
        prepare(context);
        if (ready.isEmpty()) pendingTap = true;
        else play(true);
    }

    static void key(Context context) {
        if (!CatView.prefs(context).getBoolean("meow_key",false) ||
            CatView.prefs(context).getBoolean("privacy",false)) return;
        prepare(context);
        play(false);
    }

    private static void play(boolean interrupt) {
        long now = SystemClock.uptimeMillis();
        if (ready.isEmpty() || (!interrupt && now-playedAt < LONGEST_CLIP_MS)) return;
        int previous = ready.indexOf(previousSample);
        int index = random.nextInt(ready.size() - (ready.size() > 1 && previous >= 0 ? 1 : 0));
        if (ready.size() > 1 && previous >= 0 && index >= previous) index++;
        if (interrupt && stream != 0) pool.stop(stream);
        int sample = ready.get(index);
        stream = pool.play(sample,1f,1f,1,0,1f);
        if (stream != 0) {
            previousSample = sample;
            playedAt = now;
        }
    }
}
