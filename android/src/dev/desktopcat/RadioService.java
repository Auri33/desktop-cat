package dev.desktopcat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.audiofx.Equalizer;
import android.os.IBinder;
import android.net.Uri;
import java.util.Collections;
import android.widget.Toast;
import java.io.IOException;

public final class RadioService extends Service {
    private static final String CHANNEL = "desktop_cat_radio";
    private static final int NOTIFICATION = 2;
    static final String[] EQ_NAMES = {"Низкие","Средние","Высокие"};
    static final String[] EQ_LABELS = {"−6 дБ","−3 дБ","0 дБ","+3 дБ","+6 дБ"};
    static boolean active;
    static boolean playing;
    private MediaPlayer player;
    private Equalizer equalizer;
    private AudioFocusRequest focus;
    private AudioManager audio;
    private boolean ready;
    private boolean interrupted;

    static void start(Context context) {
        if (RadioStations.selected(context) == null) return;
        try {
            context.startForegroundService(new Intent(context,RadioService.class));
        } catch (IllegalStateException unavailable) {
            Toast.makeText(context,"Откройте настройки кота, чтобы включить радио",Toast.LENGTH_SHORT).show();
        }
    }

    static void toggle(Context context) {
        if (active) context.stopService(new Intent(context,RadioService.class));
        else start(context);
    }

    static void audioSettingsChanged(Context context) {
        if (active) context.startService(new Intent(context,RadioService.class).setAction("audio-settings"));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        String action = intent == null ? "" : intent.getAction();
        if ("stop".equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if ("audio-settings".equals(action)) {
            applyVolume();
            applyEqualizer();
            return START_NOT_STICKY;
        }
        RadioStations.Station station = RadioStations.selected(this);
        if (station == null) { stopSelf(); return START_NOT_STICKY; }
        startForeground(NOTIFICATION,notification(station.name));
        release();
        AudioAttributes attributes = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        audio = getSystemService(AudioManager.class);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes).setOnAudioFocusChangeListener(this::focusChanged).build();
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            player = new MediaPlayer();
            player.setAudioAttributes(attributes);
            applyVolume();
            player.setOnPreparedListener(current -> {
                if (player != current) return;
                ready = true;
                applyEqualizer();
                if (!interrupted) { current.start(); playing = true; }
            });
            player.setOnErrorListener((current,what,extra) -> {
                if (player == current) failed();
                return true;
            });
            player.setOnCompletionListener(current -> { if (player == current) stopSelf(); });
            player.setDataSource(this,Uri.parse(station.url),Collections.singletonMap("User-Agent","DesktopCatRadio/1.0"));
            player.prepareAsync();
            active = true;
        } catch (IOException | RuntimeException error) {
            failed();
        }
        return START_NOT_STICKY;
    }

    private Notification notification(String title) {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"Спотифон",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this,0,new Intent(this,RadioService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setContentTitle("Спотифон").setContentText(title)
            .setSmallIcon(R.drawable.cat).setOngoing(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,"Остановить",stop).build()).build();
    }

    private void focusChanged(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            stopSelf();
        } else if (change < 0) {
            interrupted = true;
            if (ready && player != null && playing) { player.pause(); playing = false; }
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            interrupted = false;
            if (ready && player != null && !playing) { player.start(); playing = true; }
        }
    }

    private void applyVolume() {
        if (player == null) return;
        int choice = CatView.prefs(this).getInt("radio_volume",2);
        float volume = Math.max(0,Math.min(4,choice))/4f;
        player.setVolume(volume,volume);
    }

    private void applyEqualizer() {
        if (!ready || player == null) return;
        try {
            int[] gain = new int[3];
            boolean adjusted = false;
            for (int band=0; band<gain.length; band++) {
                int choice = CatView.prefs(this).getInt("radio_eq_"+band,2);
                gain[band] = (Math.max(0,Math.min(4,choice))-2)*300;
                adjusted |= gain[band] != 0;
            }
            if (!adjusted) {
                if (equalizer != null) equalizer.setEnabled(false);
                return;
            }
            if (equalizer == null) equalizer = new Equalizer(0,player.getAudioSessionId());
            short[] range = equalizer.getBandLevelRange();
            for (short band=0; band<equalizer.getNumberOfBands(); band++) {
                int frequency = equalizer.getCenterFreq(band);
                int target = gain[frequency < 250000 ? 0 : frequency < 4000000 ? 1 : 2];
                equalizer.setBandLevel(band,(short)Math.max(range[0],Math.min(range[1],target)));
            }
            equalizer.setEnabled(true);
        } catch (RuntimeException unavailable) {
            if (equalizer != null) { equalizer.release(); equalizer = null; }
        }
    }

    private void failed() {
        Toast.makeText(this,"Не удалось открыть радиостанцию",Toast.LENGTH_SHORT).show();
        stopSelf();
    }

    private void release() {
        ready = playing = active = interrupted = false;
        if (equalizer != null) { equalizer.release(); equalizer = null; }
        if (player != null) { player.release(); player = null; }
        if (focus != null) { audio.abandonAudioFocusRequest(focus); focus = null; }
    }

    @Override public void onDestroy() {
        release();
        super.onDestroy();
    }
}
