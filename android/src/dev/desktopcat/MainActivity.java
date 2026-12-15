package dev.desktopcat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import java.util.LinkedHashMap;
import java.util.Map;
import android.speech.tts.Voice;
import java.util.List;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.view.accessibility.AccessibilityManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private static final int IMPORT_RADIO = 2;
    private SharedPreferences prefs;
    private LinearLayout content;
    private static final int NONE = 0, WAIT_TYPING = 1, WAIT_OVERLAY = 2, WAIT_OVERLAY_ONLY = 3;
    private CatView preview;
    private TextView setupStatus;
    private int setupStep;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = CatView.prefs(this);
        setupStep = state == null ? NONE : state.getInt("setupStep",NONE);
        ScrollView scroll = new ScrollView(this);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setFocusableInTouchMode(true);
        content.setPadding(dp(20),dp(18),dp(20),dp(24));
        scroll.setFillViewport(true);
        scroll.addView(content);
        setContentView(scroll);
        TextView title = new TextView(this);
        title.setText("Кот на экране");
        title.setTextSize(28);
        content.addView(title);
        preview = new CatView(this,true);
        preview.setOnClickListener(v -> preview.pet());
        content.addView(preview,new LinearLayout.LayoutParams(-1,dp(168)));
        setupStatus = text("");
        button("Настроить мою клавиатуру",this::setup);
        button("Доступ запрещён",this::explainRestrictedSettings);
        text("Для подсветки конкретных букв можно выбрать «Клавиатуру кота».");
        button("Включить клавиатуру",() -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        button("Выбрать клавиатуру",() -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        EditText tryTyping = new EditText(this);
        tryTyping.setSingleLine();
        tryTyping.setHint("Попробуйте набрать текст");
        tryTyping.setSaveEnabled(false);
        content.addView(tryTyping);
        button("Показать поверх приложений",this::overlay);
        button("Скрыть кота поверх приложений",() -> stopService(new Intent(this,OverlayService.class)));
        button("Спотифон — радио",this::radioOptions);
        button("Окрас",() -> options("Окрас",CatView.NAMES,"coat",0,false));
        button("Размер плавающего кота",() -> options("Размер",new String[]{"Мини","Маленький","Большой"},"size",1,true));
        button("Прозрачность плавающего кота",() -> options("Прозрачность",
            new String[]{"0 % (непрозрачно)","20 %","40 %","60 %","75 %"},"transparency",0,true));
        toggle("Мяукать при касании кота","meow_click",true);
        toggle("Мяукать при наборе","meow_key",false);
        button("Громкость мяуканья",() -> options("Громкость мяуканья",Meows.VOLUME_LABELS,"meow_volume",4,false));
        toggle("Озвучивать буквы (RU / EN)","speak_letters",false);
        button("Настройки голоса",this::voiceOptions);
        text("Для сторонней клавиатуры на Android 13+ кот запрашивает одну букву перед курсором. Буквы не сохраняются. Нужен установленный голос Android.");
        LetterSpeech.prepare(this);
        toggle("Зелёный фон","green",false);
        toggle("Отключить анимацию букв","privacy",false);
        if (Updates.configured()) {
            Updates updates = new Updates(this);
            button("Проверить обновления",() -> updates.check(true));
            updates.check(false);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        boolean typing = typingEnabled();
        boolean overlay = Settings.canDrawOverlays(this);
        showSetupStatus(typing,overlay);
        setupStatus.postDelayed(() -> showSetupStatus(typingEnabled(),Settings.canDrawOverlays(this)),700);

        int returnedFrom = setupStep;
        setupStep = NONE;
        if (returnedFrom == WAIT_TYPING && typing && !overlay) {
            requestOverlay(WAIT_OVERLAY);
        } else if (overlay && (returnedFrom == WAIT_OVERLAY_ONLY ||
            (typing && (returnedFrom == WAIT_TYPING || returnedFrom == WAIT_OVERLAY)))) {
            showCat();
        }
    }

    private void showSetupStatus(boolean typing,boolean overlay) {
        setupStatus.setText("Реакция на набор: " + (typing ? "включена" : "выключена")
            + "\nПоказ поверх приложений: " + (overlay ? "разрешён" : "не разрешён"));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("setupStep",setupStep);
    }

    private boolean typingEnabled() {
        ComponentName service = new ComponentName(this,TypingAccessibilityService.class);
        AccessibilityManager manager = getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (service.equals(ComponentName.unflattenFromString(info.getId()))) return true;
        }
        return false;
    }

    private void setup() {
        if (!typingEnabled()) {
            new AlertDialog.Builder(this)
                .setTitle("Реакция на набор")
                .setMessage("Включите «Кот — реакция на набор» в специальных возможностях и вернитесь сюда. Для анимации кот использует сигнал об изменении поля. Если включена озвучка, кот запрашивает одну букву перед курсором и не сохраняет её.")
                .setPositiveButton("Открыть настройки",(dialog,which) -> {
                    setupStep = WAIT_TYPING;
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .setNeutralButton("Доступ запрещён",(dialog,which) -> explainRestrictedSettings())
                .setNegativeButton(android.R.string.cancel,null)
                .show();
        } else if (!Settings.canDrawOverlays(this)) {
            requestOverlay(WAIT_OVERLAY);
        } else {
            showCat();
        }
    }

    private void explainRestrictedSettings() {
        new AlertDialog.Builder(this)
            .setTitle("Ограниченные настройки Android")
            .setMessage("В сведениях о приложении откройте меню ⋮ и выберите «Разрешить ограниченные настройки». Затем снова откройте специальные возможности и включите «Кот — реакция на набор».")
            .setPositiveButton("О приложении",(dialog,which) -> startActivity(
                new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))))
            .setNegativeButton(android.R.string.cancel,null)
            .show();
    }

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }

    private TextView text(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(15);
        content.addView(view);
        return view;
    }

    private void button(String text,Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setOnClickListener(v -> action.run());
        content.addView(button);
    }

    private void toggle(String text,String setting,boolean defaultValue) {
        Switch toggle = new Switch(this);
        toggle.setText(text);
        toggle.setChecked(prefs.getBoolean(setting,defaultValue));
        toggle.setOnCheckedChangeListener((b,on) -> {
            prefs.edit().putBoolean(setting,on).apply();
            if (LetterSpeech.enabled(this)) LetterSpeech.prepare(this);
            else LetterSpeech.stop();
            preview.invalidate();
        });
        content.addView(toggle);
    }

    private void radioOptions() {
        RadioStations.Station current = RadioStations.selected(this);
        new AlertDialog.Builder(this).setTitle("Спотифон — радио")
            .setItems(new String[]{RadioService.active ? "Остановить радио" : "Включить "+(current == null ? "радио" : current.name),
                "Выбрать станцию","Импортировать M3U / M3U8","Громкость радио","Эквалайзер"},(dialog,choice) -> {
                if (choice == 0) RadioService.toggle(this);
                else if (choice == 1) chooseStation();
                else if (choice == 2) {
                    Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(picker,IMPORT_RADIO);
                } else if (choice == 3) {
                    options("Громкость радио",RadioStations.VOLUME_LABELS,"radio_volume",2,false);
                } else radioEqualizer();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void radioEqualizer() {
        new AlertDialog.Builder(this).setTitle("Эквалайзер Спотифона")
            .setItems(new String[]{"Низкие","Средние","Высокие","Сбросить"},(dialog,band) -> {
                if (band == 3) {
                    prefs.edit().remove("radio_eq_0").remove("radio_eq_1").remove("radio_eq_2").apply();
                    RadioService.audioSettingsChanged(this);
                } else {
                    options(RadioService.EQ_NAMES[band],RadioService.EQ_LABELS,"radio_eq_"+band,2,false);
                }
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void chooseStation() {
        List<RadioStations.Station> stations = RadioStations.stations(this);
        if (stations.isEmpty()) return;
        String[] labels = new String[stations.size()];
        for (int i=0; i<stations.size(); i++) labels[i] = stations.get(i).name;
        new AlertDialog.Builder(this).setTitle("Радиостанции")
            .setItems(labels,(dialog,index) -> {
                prefs.edit().putString("radio_station",stations.get(index).url)
                    .putInt("coat",CatView.RADIO_COAT).apply();
                RadioService.start(this);
                preview.invalidate();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if (request != IMPORT_RADIO || result != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        new Thread(() -> {
            boolean imported = false;
            try {
                imported = RadioStations.importPlaylist(this,uri);
            } catch (java.io.IOException | RuntimeException ignored) {
                // A provider can revoke access between selection and reading.
            }
            final boolean success = imported;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (success) chooseStation();
                else Toast.makeText(this,"Не найдено станций с прямыми ссылками HTTP(S)",Toast.LENGTH_LONG).show();
            });
        },"desktop-cat-m3u-import").start();
    }

    private void voiceOptions() {
        new AlertDialog.Builder(this).setTitle("Настройки голоса")
            .setItems(new String[]{"Скорость","Высота","Громкость","Движок TTS","Русский голос","Английский голос"},(dialog,field) -> {
                if (field == 3) { chooseEngine(); return; }
                if (field >= 4) {
                    chooseVoice(field == 4 ? "ru" : "en",field == 4 ? "Русский голос" : "Английский голос");
                    return;
                }
                int[] levels = LetterSpeech.LEVELS[field];
                String[] labels = new String[levels.length];
                for (int i=0; i<levels.length; i++) labels[i] = levels[i]+" %";
                options(LetterSpeech.CONTROL_NAMES[field],labels,LetterSpeech.CONTROL_KEYS[field],
                    LetterSpeech.DEFAULTS[field],false);
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void chooseEngine() {
        PackageManager packages = getPackageManager();
        Map<String,String> installed = new LinkedHashMap<>();
        installed.put("","Системный по умолчанию");
        for (ResolveInfo service : packages.queryIntentServices(new Intent("android.intent.action.TTS_SERVICE"),0)) {
            installed.putIfAbsent(service.serviceInfo.packageName,service.loadLabel(packages).toString());
        }
        String[] engines = installed.keySet().toArray(new String[0]);
        String[] labels = installed.values().toArray(new String[0]);
        int checked = java.util.Arrays.asList(engines).indexOf(prefs.getString("tts_engine",""));
        new AlertDialog.Builder(this).setTitle("Движок TTS")
            .setSingleChoiceItems(labels,checked,(dialog,index) -> {
                prefs.edit().putString("tts_engine",engines[index]).apply();
                dialog.dismiss();
                LetterSpeech.configure(this,null);
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void chooseVoice(String language,String title) {
        LetterSpeech.configure(this,tts -> {
            if (isFinishing() || isDestroyed()) return;
            if (tts == null) {
                Toast.makeText(this,"Движок TTS недоступен",Toast.LENGTH_SHORT).show();
                return;
            }
            List<Voice> voices = LetterSpeech.voices(language);
            if (voices.isEmpty()) {
                Toast.makeText(this,"Установите автономный голос этого языка для выбранного движка",Toast.LENGTH_LONG).show();
                return;
            }
            String[] labels = new String[voices.size()+1];
            labels[0] = "Автоматически";
            String key = "tts_voice_"+language;
            String preferred = prefs.getString(key,"");
            int checked = 0;
            for (int i=0; i<voices.size(); i++) {
                Voice voice = voices.get(i);
                labels[i+1] = voice.getName()+" · "+voice.getLocale().toLanguageTag();
                if (preferred.equals(voice.getName())) checked = i+1;
            }
            new AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(labels,checked,(dialog,index) -> {
                    prefs.edit().putString(key,index == 0 ? "" : voices.get(index-1).getName()).apply();
                    dialog.dismiss();
                }).setNegativeButton(android.R.string.cancel,null).show();
        });
    }

    private void options(String title,String[] values,String key,int fallback,boolean refreshOverlay) {
        new AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(values,prefs.getInt(key,fallback),(dialog,selection) -> {
                prefs.edit().putInt(key,selection).apply();
                if ("radio_volume".equals(key) || key.startsWith("radio_eq_")) RadioService.audioSettingsChanged(this);
                dialog.dismiss();
                if (refreshOverlay && OverlayService.visible) startForegroundService(new Intent(this,OverlayService.class));
                preview.invalidate();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void overlay() {
        if (Settings.canDrawOverlays(this)) showCat();
        else requestOverlay(WAIT_OVERLAY_ONLY);
    }

    private void requestOverlay(int step) {
        setupStep = step;
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
        Toast.makeText(this,"Разрешите показ поверх приложений и вернитесь к коту",Toast.LENGTH_LONG).show();
    }

    private void showCat() {
        showSetupStatus(typingEnabled(),true);
        startForegroundService(new Intent(this,OverlayService.class));
    }
}
