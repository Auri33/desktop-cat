package dev.desktopcat;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.SystemClock;
import android.util.SparseIntArray;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

final class Meows {
    static final String[] VOLUME_LABELS = {"0 %","25 %","50 %","75 %","100 %"};
    private static final long LONGEST_CLIP_MS = 1600;
    private static final Random random = new Random();
    private static final List<Integer> cats = new ArrayList<>();
    private static final List<Integer> bells = new ArrayList<>();
    private static final List<Integer> griffin = new ArrayList<>();
    private static final List<Integer> wallE = new ArrayList<>();
    private static final List<Integer> pikachu = new ArrayList<>();
    private static final int[] PIKACHU_DURATIONS_MS = {1364,7103,3571,2698,2785,2162,7668,2216,1040};
    private static final List<Integer> frogCat = new ArrayList<>();
    private static final List<Integer> dale = new ArrayList<>();
    private static final int[] DALE_DURATIONS_MS = {2954,3370,5538};
    private static final List<Integer> chip = new ArrayList<>();
    private static final List<Integer> eve = new ArrayList<>();
    private static final List<Integer> gizmo = new ArrayList<>();
    private static final int[] GIZMO_DURATIONS_MS = {2026,4978,3292,6049,2198,8177,734};
    private static final SparseIntArray sampleDurations = new SparseIntArray();
    private static final Map<Integer,List<Integer>> loading = new HashMap<>();
    private static SoundPool pool;
    private static int previousSample;
    private static int stream;
    private static long playedAt = -LONGEST_CLIP_MS;
    private static boolean pendingTap;
    private static long playingDuration;

    private Meows() {}

    static void prepare(Context context) {
        if (pool != null) return;
        AudioAttributes audio = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
        pool = new SoundPool.Builder().setMaxStreams(1).setAudioAttributes(audio).build();
        Context app = context.getApplicationContext();
        pool.setOnLoadCompleteListener((soundPool,sample,status) -> {
            List<Integer> pack = loading.remove(sample);
            if (status != 0 || pack == null) return;
            pack.add(sample);
            if (pendingTap && pack == samples(app)) {
                pendingTap = false;
                play(app,true);
            }
        });
        load(context,"meow/meow-",cats,4);
        load(context,"holiday/bells-",bells,4);
        load(context,"griffin/voice-",griffin,11);
        load(context,"wall-e/robot-",wallE,4);
        load(context,"gizmo/sound-",gizmo,GIZMO_DURATIONS_MS.length);
        load(context,"chip/tone-",chip,4);
        load(context,"dale/tone-",dale,DALE_DURATIONS_MS.length);
        load(context,"pikachu/sound-",pikachu,PIKACHU_DURATIONS_MS.length);
        load(context,"frog-cat/croak-",frogCat,3);
        load(context,"meow/meow-",frogCat,3);
        load(context,"eve/tone-",eve,4);
    }

    private static void load(Context context,String prefix,List<Integer> pack,int count) {
        for (int i=1; i<=count; i++) {
            try (AssetFileDescriptor wav = context.getAssets().openFd(prefix+i+".wav")) {
                int sample = pool.load(wav,1);
                if (sample != 0) {
                    loading.put(sample,pack);
                    if (pack == dale) sampleDurations.put(sample,DALE_DURATIONS_MS[i-1]);
                    if (pack == gizmo) sampleDurations.put(sample,GIZMO_DURATIONS_MS[i-1]);
                    if (pack == pikachu) sampleDurations.put(sample,PIKACHU_DURATIONS_MS[i-1]);
                }
            } catch (IOException ignored) {
                // Leave unavailable samples out of the rotation.
            }
        }
    }

    static void tap(Context context) {
        if (!CatView.prefs(context).getBoolean("meow_click",true)) return;
        prepare(context);
        if (samples(context).isEmpty()) pendingTap = true;
        else play(context,true);
    }

    static void key(Context context) {
        if (CatView.radioSelected(context)) return;
        if (!CatView.prefs(context).getBoolean("meow_key",false) ||
            CatView.prefs(context).getBoolean("privacy",false)) return;
        prepare(context);
        play(context,false);
    }

    private static List<Integer> samples(Context context) {
        if (CatView.pikachuSelected(context)) return pikachu;
        if (CatView.frogCatSelected(context)) return frogCat;
        if (CatView.daleSelected(context)) return dale;
        if (CatView.chipSelected(context)) return chip;
        if (CatView.eveSelected(context)) return eve;
        if (CatView.gizmoSelected(context)) return gizmo;
        if (CatView.wallESelected(context)) return wallE;
        if (CatView.griffinSelected(context)) return griffin;
        return CatView.treeSelected(context) ? bells : cats;
    }

    private static void play(Context context,boolean interrupt) {
        int selected = CatView.prefs(context).getInt("meow_volume",4);
        float volume = selected >= 0 && selected < VOLUME_LABELS.length ? selected/4f : 1f;
        if (volume == 0f) return;
        long now = SystemClock.uptimeMillis();
        List<Integer> ready = samples(context);
        if (ready.isEmpty() || (!interrupt && now-playedAt < playingDuration)) return;
        int previous = ready.indexOf(previousSample);
        int index = random.nextInt(ready.size() - (ready.size() > 1 && previous >= 0 ? 1 : 0));
        if (ready.size() > 1 && previous >= 0 && index >= previous) index++;
        if (interrupt && stream != 0) pool.stop(stream);
        int sample = ready.get(index);
        stream = pool.play(sample,volume,volume,1,0,1f);
        if (stream != 0) {
            previousSample = sample;
            playedAt = now;
            playingDuration = ready == griffin ? 2500 : ready == bells ? 1040 : ready == wallE ? 530 : ready == eve ? 500
                : ready == chip ? 500 : ready == frogCat ? 2540
                : sampleDurations.get(sample,(int)LONGEST_CLIP_MS);
        }
    }
}
