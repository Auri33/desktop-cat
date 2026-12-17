package dev.desktopcat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.res.Configuration;
import java.util.Arrays;
import java.util.Locale;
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

    private static final String[] UI_LANGUAGE_CODES = {"ru","en","lt"};

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(localizedContext(base));
    }

    static Context localizedContext(Context base) {
        String code = CatView.prefs(base).getString("ui_language","ru");
        Locale locale = Locale.forLanguageTag(code);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }

    private void chooseLanguage() {
        String current = prefs.getString("ui_language","ru");
        int selected = Arrays.asList(UI_LANGUAGE_CODES).indexOf(current);
        new AlertDialog.Builder(this).setTitle(R.string.language)
            .setSingleChoiceItems(new String[]{"Русский","English","Lietuvių"},selected,(dialog,index) -> {
                dialog.dismiss();
                if (!UI_LANGUAGE_CODES[index].equals(current)) {
                    prefs.edit().putString("ui_language",UI_LANGUAGE_CODES[index]).apply();
                    recreate();
                }
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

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
        title.setText(getString(R.string.app_name));
        title.setTextSize(28);
        content.addView(title);
        button(getString(R.string.play_radio),() -> {
            if (!RadioService.active) RadioService.start(this);
        });
        button(getString(R.string.stop_radio),() -> RadioService.stop(this));
        preview = new CatView(this,true);
        preview.setOnClickListener(v -> preview.pet());
        content.addView(preview,new LinearLayout.LayoutParams(-1,dp(168)));
        button(getString(R.string.language),this::chooseLanguage);
        if (Updates.configured()) {
            Updates updates = new Updates(this);
            button(getString(R.string.check_updates),() -> updates.check(true));
            updates.check(false);
        }
        setupStatus = text("");
        button(getString(R.string.setup_keyboard),this::setup);
        button(getString(R.string.access_denied),this::explainRestrictedSettings);
        text(getString(R.string.keyboard_hint));
        button(getString(R.string.enable_keyboard),() -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        button(getString(R.string.select_keyboard),() -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        EditText tryTyping = new EditText(this);
        tryTyping.setSingleLine();
        tryTyping.setHint(getString(R.string.typing_hint));
        tryTyping.setSaveEnabled(false);
        content.addView(tryTyping);
        button(getString(R.string.show_overlay),this::overlay);
        button(getString(R.string.hide_overlay),() -> stopService(new Intent(this,OverlayService.class)));
        button(getString(R.string.spotiphone_radio),this::radioOptions);
        button(getString(R.string.coat),() -> options(getString(R.string.coat),getResources().getStringArray(R.array.coat_names),"coat",0,false));
        button(getString(R.string.overlay_size),() -> options(getString(R.string.size),new String[]{getString(R.string.mini),getString(R.string.small),getString(R.string.large)},"size",1,true));
        button(getString(R.string.overlay_transparency),() -> options(getString(R.string.transparency),
            new String[]{getString(R.string.opaque),"20 %","40 %","60 %","75 %"},"transparency",0,true));
        toggle(getString(R.string.meow_click),"meow_click",true);
        toggle(getString(R.string.meow_key),"meow_key",false);
        button(getString(R.string.meow_volume),() -> options(getString(R.string.meow_volume),Meows.VOLUME_LABELS,"meow_volume",4,false));
        toggle(getString(R.string.speech),"speak_letters",false);
        button(getString(R.string.voice_settings),this::voiceOptions);
        text(getString(R.string.speech_hint));
        LetterSpeech.prepare(this);
        toggle(getString(R.string.green),"green",false);
        toggle(getString(R.string.disable_letters),"privacy",false);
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
        setupStatus.setText(getString(typing ? R.string.typing_on : R.string.typing_off)
            + "\n" + getString(overlay ? R.string.overlay_on : R.string.overlay_off));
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
                .setTitle(getString(R.string.typing_reaction))
                .setMessage(getString(R.string.enable_reaction_hint))
                .setPositiveButton(getString(R.string.open_settings),(dialog,which) -> {
                    setupStep = WAIT_TYPING;
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                })
                .setNeutralButton(getString(R.string.access_denied),(dialog,which) -> explainRestrictedSettings())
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
            .setTitle(getString(R.string.restricted_settings))
            .setMessage(getString(R.string.restricted_hint))
            .setPositiveButton(getString(R.string.app_info),(dialog,which) -> startActivity(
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
        new AlertDialog.Builder(this).setTitle(getString(R.string.spotiphone_radio))
            .setItems(new String[]{RadioService.active ? getString(R.string.stop_radio) : (current == null ? getString(R.string.play_radio) : getString(R.string.play_station,current.name)),
                getString(R.string.select_station),getString(R.string.import_m3u),getString(R.string.radio_volume),getString(R.string.equalizer)},(dialog,choice) -> {
                if (choice == 0) RadioService.toggle(this);
                else if (choice == 1) chooseStation();
                else if (choice == 2) {
                    Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                        .addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(picker,IMPORT_RADIO);
                } else if (choice == 3) {
                    options(getString(R.string.radio_volume),RadioStations.VOLUME_LABELS,"radio_volume",2,false);
                } else radioEqualizer();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void radioEqualizer() {
        new AlertDialog.Builder(this).setTitle(getString(R.string.radio_eq))
            .setItems(new String[]{getString(R.string.low),getString(R.string.mid),getString(R.string.high),getString(R.string.reset)},(dialog,band) -> {
                if (band == 3) {
                    prefs.edit().remove("radio_eq_0").remove("radio_eq_1").remove("radio_eq_2").apply();
                    RadioService.audioSettingsChanged(this);
                } else {
                    options(getResources().getStringArray(R.array.eq_bands)[band],getResources().getStringArray(R.array.eq_levels),"radio_eq_"+band,2,false);
                }
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void chooseStation() {
        List<RadioStations.Station> stations = RadioStations.stations(this);
        if (stations.isEmpty()) return;
        String[] labels = new String[stations.size()];
        for (int i=0; i<stations.size(); i++) labels[i] = stations.get(i).name;
        new AlertDialog.Builder(this).setTitle(getString(R.string.radio_stations))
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
                else Toast.makeText(this,getString(R.string.import_error),Toast.LENGTH_LONG).show();
            });
        },"desktop-cat-m3u-import").start();
    }

    private void voiceOptions() {
        String[] labelsBySetting = {getString(R.string.rate),getString(R.string.pitch),getString(R.string.volume),getString(R.string.tts_engine),
            getString(R.string.russian_voice),getString(R.string.english_voice),getString(R.string.lithuanian_voice)};
        new AlertDialog.Builder(this).setTitle(getString(R.string.voice_settings))
            .setItems(labelsBySetting,(dialog,field) -> {
                if (field == 3) { chooseEngine(); return; }
                if (field >= 4) {
                    chooseVoice(CatKeyboard.LANGUAGES[field-4],labelsBySetting[field]);
                    return;
                }
                int[] levels = LetterSpeech.LEVELS[field];
                String[] labels = new String[levels.length];
                for (int i=0; i<levels.length; i++) labels[i] = levels[i]+" %";
                options(labelsBySetting[field],labels,LetterSpeech.CONTROL_KEYS[field],
                    LetterSpeech.DEFAULTS[field],false);
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void chooseEngine() {
        PackageManager packages = getPackageManager();
        Map<String,String> installed = new LinkedHashMap<>();
        installed.put("",getString(R.string.system_default));
        for (ResolveInfo service : packages.queryIntentServices(new Intent("android.intent.action.TTS_SERVICE"),0)) {
            installed.putIfAbsent(service.serviceInfo.packageName,service.loadLabel(packages).toString());
        }
        String[] engines = installed.keySet().toArray(new String[0]);
        String[] labels = installed.values().toArray(new String[0]);
        int checked = Arrays.asList(engines).indexOf(prefs.getString("tts_engine",""));
        new AlertDialog.Builder(this).setTitle(getString(R.string.tts_engine))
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
                Toast.makeText(this,getString(R.string.tts_unavailable),Toast.LENGTH_SHORT).show();
                return;
            }
            List<Voice> voices = LetterSpeech.voices(language);
            if (voices.isEmpty()) {
                Toast.makeText(this,getString(R.string.install_voice),Toast.LENGTH_LONG).show();
                return;
            }
            String[] labels = new String[voices.size()+1];
            labels[0] = getString(R.string.auto_voice);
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
        Toast.makeText(this,getString(R.string.allow_overlay_hint),Toast.LENGTH_LONG).show();
    }

    private void showCat() {
        showSetupStatus(typingEnabled(),true);
        startForegroundService(new Intent(this,OverlayService.class));
    }
}
