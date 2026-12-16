package dev.desktopcat;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

final class LetterSpeech {
    private static final String RUSSIAN = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя";
    private static final String[] RU_NAMES = {
        "а","бэ","вэ","гэ","дэ","е","ё","жэ","зэ","и","и краткое","ка","эль","эм","эн","о",
        "пэ","эр","эс","тэ","у","эф","ха","цэ","чэ","ша","ща","твёрдый знак","ы","мягкий знак","э","ю","я"
    };
    private static final String[] EN_NAMES = {
        "ay","bee","cee","dee","ee","eff","gee","aitch","eye","jay","kay","ell","em","en","oh",
        "pee","queue","ar","ess","tee","you","vee","double you","ex","why","zee"
    };
    private static final String LITHUANIAN = "aąbcčdeęėfghiįyjklmnoprsštuųūvzž";
    private static final String[] LT_NAMES = {
        "a","a nosinė","bė","cė","čė","dė","e","e nosinė","ė","ef","gė","ha","i","i nosinė",
        "y ilgoji","jot","ka","el","em","en","o","pė","er","es","eš","tė","u","u nosinė",
        "ū ilgoji","vė","zė","žė"
    };
    static final String[] CONTROL_KEYS = {"voice_rate","voice_pitch","voice_volume"};
    static final int[][] LEVELS = {{75,100,135,165},{75,100,130},{25,50,75,100,150,200}};
    static final int[] DEFAULTS = {2,1,4};
    private static int audioSession;
    private static LoudnessEnhancer enhancer;
    private static TextToSpeech engine;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static String engineName;
    private static boolean ready;
    private static int generation;
    private static Consumer<TextToSpeech> onReady;
    private static List<Voice> russianVoices, englishVoices, lithuanianVoices;

    private LetterSpeech() {}

    static boolean enabled(Context context) {
        SharedPreferences prefs = CatView.prefs(context);
        return prefs.getBoolean("speak_letters",false) && !prefs.getBoolean("privacy",false);
    }

    static void prepare(Context context) {
        if (enabled(context)) configure(context,null);
    }

    static void configure(Context context,Consumer<TextToSpeech> callback) {
        String requested = CatView.prefs(context).getString("tts_engine","");
        if (engine != null && requested.equals(engineName)) {
            if (callback != null) {
                if (ready) callback.accept(engine);
                else onReady = callback;
            }
            return;
        }
        if (engine != null) engine.shutdown();
        ready = false;
        engineName = requested;
        onReady = callback;
        int request = ++generation;
        engine = new TextToSpeech(context.getApplicationContext(),status -> main.post(() -> {
            if (request != generation) return;
            ready = status == TextToSpeech.SUCCESS;
            Consumer<TextToSpeech> complete = onReady;
            onReady = null;
            if (ready) {
                engine.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
                Set<Voice> installed = engine.getVoices();
                russianVoices = offlineVoices(installed,"ru");
                englishVoices = offlineVoices(installed,"en");
                lithuanianVoices = offlineVoices(installed,"lt");
            } else {
                engine.shutdown();
                engine = null;
            }
            if (complete != null) complete.accept(engine);
        }),requested.isEmpty() ? null : requested);
    }

    static List<Voice> voices(String language) {
        switch (language) {
            case "ru": return russianVoices;
            case "lt": return lithuanianVoices;
            default: return englishVoices;
        }
    }

    private static List<Voice> offlineVoices(Set<Voice> voices,String language) {
        List<Voice> available = new ArrayList<>();
        if (voices == null) return available;
        for (Voice voice : voices) {
            Set<String> features = voice.getFeatures();
            if (language.equals(voice.getLocale().getLanguage()) && !voice.isNetworkConnectionRequired()
                && (features == null || !features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                available.add(voice);
            }
        }
        available.sort(Comparator.comparing(Voice::getName));
        return available;
    }

    private static Voice preferredVoice(SharedPreferences prefs,String language) {
        String name = prefs.getString("tts_voice_"+language,"");
        List<Voice> available = voices(language);
        for (Voice voice : available) {
            if (voice.getName().equals(name)) return voice;
        }
        return available.isEmpty() ? null : available.get(0);
    }

    static void speak(Context context,char character,String inputLanguage) {
        if (!enabled(context)) return;
        prepare(context);
        char lower = Character.toLowerCase(character);
        int ru = RUSSIAN.indexOf(lower);
        if (!ready || engine.isSpeaking()) return;
        int lt = LITHUANIAN.indexOf(lower);
        boolean ascii = lower >= 'a' && lower <= 'z';
        String language, name;
        if (lt >= 0 && (!ascii || "lt".equals(inputLanguage))) {
            language = "lt";
            name = LT_NAMES[lt];
        } else if (ascii) {
            language = "en";
            name = EN_NAMES[lower-'a'];
        } else if (ru >= 0) {
            language = "ru";
            name = RU_NAMES[ru];
        } else {
            return;
        }
        SharedPreferences prefs = CatView.prefs(context);
        Voice voice = preferredVoice(prefs,language);
        if (voice == null) return;
        if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return;
        engine.setSpeechRate(level(prefs,0)/100f);
        engine.setPitch(level(prefs,1)/100f);
        Bundle audio = new Bundle();
        applyVolume(context,audio,level(prefs,2));
        engine.speak(name,TextToSpeech.QUEUE_FLUSH,audio,"letter");
    }

    private static void applyVolume(Context context,Bundle audio,int volume) {
        audio.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,Math.min(1f,volume/100f));
        try {
            if (volume > 100 && enhancer == null) {
                AudioManager manager = context.getSystemService(AudioManager.class);
                audioSession = manager.generateAudioSessionId();
                if (audioSession <= 0) return;
                enhancer = new LoudnessEnhancer(audioSession);
            }
            if (enhancer != null) {
                if (volume > 100) {
                    int millibels = (int)Math.round(2000*Math.log10(volume/100.0));
                    enhancer.setTargetGain(millibels);
                    if (enhancer.setEnabled(true) == 0) {
                        audio.putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID,audioSession);
                    }
                } else {
                    enhancer.setEnabled(false);
                }
            }
        } catch (RuntimeException unavailable) {
            if (enhancer != null) {
                enhancer.release();
                enhancer = null;
            }
        }
    }

    private static int level(SharedPreferences prefs,int field) {
        int selected = prefs.getInt(CONTROL_KEYS[field],DEFAULTS[field]);
        return LEVELS[field][selected >= 0 && selected < LEVELS[field].length ? selected : DEFAULTS[field]];
    }

    static void stop() {
        if (engine != null) engine.stop();
    }
}
