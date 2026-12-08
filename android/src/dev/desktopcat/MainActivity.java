package dev.desktopcat;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class MainActivity extends Activity {
    private SharedPreferences prefs;
    private LinearLayout content;
    private CatView preview;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        prefs = CatView.prefs(this);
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
        text("Кот повторяет нажатия на своей клавиатуре. Чтобы он печатал вместе с вами в других приложениях, включите и выберите «Клавиатуру кота».");
        button("Включить клавиатуру",() -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        button("Выбрать клавиатуру",() -> getSystemService(InputMethodManager.class).showInputMethodPicker());
        EditText tryTyping = new EditText(this);
        tryTyping.setSingleLine();
        tryTyping.setHint("Попробуйте набрать текст");
        tryTyping.setSaveEnabled(false);
        content.addView(tryTyping);
        button("Показать поверх приложений",this::overlay);
        button("Скрыть кота поверх приложений",() -> stopService(new Intent(this,OverlayService.class)));
        button("Окрас",() -> options("Окрас",CatView.NAMES,"coat",0,false));
        button("Размер плавающего кота",() -> options("Размер",new String[]{"Мини","Маленький","Большой"},"size",1,true));
        toggle("Зелёный фон","green");
        toggle("Отключить анимацию букв","privacy");
        if (Updates.configured()) {
            Updates updates = new Updates(this);
            button("Проверить обновления",() -> updates.check(true));
            updates.check(false);
        }
    }

    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }

    private void text(String value) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(15);
        content.addView(view);
    }

    private void button(String text,Runnable action) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setOnClickListener(v -> action.run());
        content.addView(button);
    }

    private void toggle(String text,String setting) {
        Switch toggle = new Switch(this);
        toggle.setText(text);
        toggle.setChecked(prefs.getBoolean(setting,false));
        toggle.setOnCheckedChangeListener((b,on) -> {
            prefs.edit().putBoolean(setting,on).apply();
            preview.invalidate();
        });
        content.addView(toggle);
    }

    private void options(String title,String[] values,String key,int fallback,boolean resize) {
        new AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(values,prefs.getInt(key,fallback),(dialog,selection) -> {
                prefs.edit().putInt(key,selection).apply();
                dialog.dismiss();
                if (resize && OverlayService.visible) startForegroundService(new Intent(this,OverlayService.class));
                preview.invalidate();
            }).setNegativeButton(android.R.string.cancel,null).show();
    }

    private void overlay() {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));
            Toast.makeText(this,"Разрешите показ поверх приложений и нажмите кнопку ещё раз",Toast.LENGTH_LONG).show();
            return;
        }
        startForegroundService(new Intent(this,OverlayService.class));
    }
}

