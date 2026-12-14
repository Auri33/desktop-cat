package dev.desktopcat;

import android.content.Context;
import android.content.SharedPreferences;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import java.util.Set;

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
    private static TextToSpeech engine;
    private static Voice russian, english;

    private LetterSpeech() {}

    static boolean enabled(Context context) {
        SharedPreferences prefs = CatView.prefs(context);
        return prefs.getBoolean("speak_letters",false) && !prefs.getBoolean("privacy",false);
    }

    static void prepare(Context context) {
        if (engine != null || !enabled(context)) return;
        engine = new TextToSpeech(context.getApplicationContext(),status -> {
            if (status != TextToSpeech.SUCCESS) return;
            engine.setSpeechRate(1.35f);
            Set<Voice> voices = engine.getVoices();
            if (voices == null) return;
            for (Voice voice : voices) {
                if (voice.isNetworkConnectionRequired()
                    || voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)) continue;
                String language = voice.getLocale().getLanguage();
                if ("ru".equals(language) && russian == null) russian = voice;
                if ("en".equals(language) && english == null) english = voice;
            }
        });
    }

    static void speak(Context context,char character) {
        if (!enabled(context)) return;
        prepare(context);
        char lower = Character.toLowerCase(character);
        int ru = RUSSIAN.indexOf(lower);
        boolean latin = lower >= 'a' && lower <= 'z';
        Voice voice = latin ? english : ru >= 0 ? russian : null;
        if (voice == null || engine.isSpeaking()) return;
        if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return;
        String name = latin ? EN_NAMES[lower-'a'] : RU_NAMES[ru];
        engine.speak(name,TextToSpeech.QUEUE_FLUSH,null,"letter");
    }

    static void stop() {
        if (engine != null) engine.stop();
    }
}
