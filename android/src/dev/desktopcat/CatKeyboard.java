package dev.desktopcat;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import java.util.Locale;

public final class CatKeyboard extends InputMethodService {
    static final String[] LANGUAGES = {"ru", "en", "lt"};
    private static final String[] LANGUAGE_NAMES = {"Русский", "English", "Lietuvių"};
    static final String[][] LETTER_ROWS = {
        {"йцукенгшщзхъ", "фывапролджэ", "ячсмитьбюё"},
        {"qwertyuiop", "asdfghjkl", "zxcvbnm"},
        {"qwertyuiopąč", "asdfghjklęėį", "zxcvbnmšųūž"}
    };
    private static final String[] SYMBOLS = {"@#$%&*-+()", ".,!?/:;'=\"", "_~^<>[]{}"};
    private static final String[] EMOJI_CATEGORIES = {"😊", "❤️", "🐱", "🎉"};
    private static final String[][] EMOJI = {
        {"😀","😃","😄","😁","😆","😂","🤣","😊","🙂","🙃","😉","😍","🥰","😘","😎","🤔","🙄","😴","😭","😅","😇","🤭","🫠","🥹","😱","😤","🤗"},
        {"❤️","🩷","🧡","💛","💚","💙","💜","🖤","🤍","💔","💕","💖","💗","💞","💌","👍","👎","👏","🙌","🙏","👋","🤝","💪","👌","✌️","🫶","🤟"},
        {"🐱","😺","😸","😻","😹","😼","🐈","🐈‍⬛","🐶","🐻","🐼","🦊","🐰","🐭","🦉","🐸","🐥","🦋","🐝","🌷","🌻","🍀","🌈","🌙","⭐","☀️","🌿"},
        {"🎉","🎊","🎁","🎂","🎈","✨","💫","🔥","💯","✅","❌","📌","💡","📷","🎶","☕","🍕","🍔","🍟","🍦","🍓","🍰","🍵","🥳","🏆","🎮","🚀"}
    };
    private static final int PANEL = 0xffe6e3ef;
    private static final int KEY = 0xfffffcff;
    private static final int ACTION = 0xffd5cfe7;
    private static final int ACCENT = 0xffcae8dc;
    private LinearLayout surface, controls;
    private int language;
    private boolean shift, symbols, emoji, secret;
    private int category;
    private final int[] location = new int[2];

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        android.content.SharedPreferences prefs = CatView.prefs(this);
        language = prefs.getInt("keyboard_language",prefs.getBoolean("russian",true) ? 0 : 1);
        if (language < 0 || language >= LANGUAGES.length) language = 0;
        surface = new LinearLayout(this);
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setBackgroundColor(PANEL);
        CatView cat = new CatView(this,true);
        surface.addView(cat,new LinearLayout.LayoutParams(-1,dp(wide() ? 56 : 104)));
        cat.setOnTouchListener((v,event) -> gaze(v,event));
        cat.setOnClickListener(v -> cat.pet());
        controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(3),0,dp(3),dp(4));
        surface.addView(controls,new LinearLayout.LayoutParams(-1,-2));
        render();
        return surface;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info,restarting);
        int type = info.inputType & InputType.TYPE_MASK_CLASS;
        int variant = info.inputType & InputType.TYPE_MASK_VARIATION;
        secret = (type == InputType.TYPE_CLASS_TEXT && (variant == InputType.TYPE_TEXT_VARIATION_PASSWORD
            || variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            || variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
            || (type == InputType.TYPE_CLASS_NUMBER && variant == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        CatView.keyboardPrivacy(true,secret);
        symbols = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE;
        emoji = false;
        shift = false;
        if (controls != null) render();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        secret = false;
        CatView.keyboardPrivacy(false,false);
    }

    private boolean wide() {
        return getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    }

    private int dp(float value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void render() {
        controls.removeAllViews();
        CatView.layout(language,symbols);
        LinearLayout toolbar = row(wide() ? 30 : 36);
        key(toolbar,emoji ? "АБВ" : "☺","Эмодзи",1,emoji ? ACCENT : ACTION,18,() -> { emoji=!emoji; render(); });
        key(toolbar,LANGUAGES[language].toUpperCase(Locale.ROOT),"Сменить раскладку",1,ACTION,14,this::language);
        key(toolbar,"Вставить","Вставить из буфера",1.5f,ACTION,14,this::paste);
        toolbar.getChildAt(2).setEnabled(!secret);
        key(toolbar,"⚙","Настройки кота",1,ACTION,18,() ->
            startActivity(new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        key(toolbar,"⋯","Выбрать клавиатуру",1,ACTION,20,() ->
            getSystemService(InputMethodManager.class).showInputMethodPicker());

        int height = wide() ? 35 : 46;
        if (emoji) {
            renderEmoji(height);
        } else {
            addCharacters(row(wide() ? 32 : 39),"1234567890",false);
            String[] letters = symbols ? SYMBOLS : LETTER_ROWS[language];
            for (int i=0; i<letters.length; i++) {
                LinearLayout keys = row(height);
                if (i == 1 && !symbols && language == 1) keys.setPadding(dp(16),0,dp(16),0);
                if (i == 2 && !symbols) {
                    key(keys,"⇧","Верхний регистр",1.15f,shift ? ACCENT : ACTION,21,() -> { shift=!shift; render(); });
                }
                addCharacters(keys,letters[i],shift && !symbols);
                if (i == 2) key(keys,"⌫","Удалить",1.15f,ACTION,19,this::backspace);
            }
        }

        LinearLayout bottom = row(height);
        key(bottom,symbols || emoji ? "АБВ" : "!#1","Буквы или символы",1.25f,ACTION,16,() -> {
            symbols = !emoji && !symbols;
            emoji = false;
            shift = false;
            render();
        });
        key(bottom,LANGUAGES[language].toUpperCase(Locale.ROOT),"Сменить раскладку",1,ACTION,15,this::language);
        key(bottom,",","Запятая",0.85f,KEY,22,() -> type(","));
        key(bottom,LANGUAGE_NAMES[language],"Пробел",3.9f,KEY,15,() -> type(" "));
        key(bottom,".","Точка",0.85f,KEY,22,() -> type("."));
        key(bottom,"↵","Ввод",1.3f,ACCENT,22,this::enter);

        android.content.res.Resources labels = MainActivity.localizedContext(this).getResources();
        LinearLayout radio = row(wide() ? 32 : 46);
        String start = labels.getString(R.string.play_radio);
        String stop = labels.getString(R.string.stop_radio);
        key(radio,start,start,1,ACCENT,14,() -> {
            if (!RadioService.active) RadioService.start(this);
        });
        key(radio,stop,stop,1,ACTION,14,() -> RadioService.stop(this));
    }

    private void renderEmoji(int height) {
        LinearLayout tabs = row(wide() ? 32 : 39);
        String[] descriptions = {"Лица", "Сердца и жесты", "Животные и природа", "Праздники и предметы"};
        for (int i=0; i<EMOJI_CATEGORIES.length; i++) {
            final int choice = i;
            key(tabs,EMOJI_CATEGORIES[i],descriptions[i],1,category == i ? ACCENT : ACTION,19,
                () -> { category=choice; render(); });
        }
        key(tabs,"⌫","Удалить",1,ACTION,19,this::backspace);
        for (int r=0; r<3; r++) {
            LinearLayout keys = row(height);
            for (int col=0; col<9; col++) {
                String value = EMOJI[category][r*9+col];
                key(keys,value,value,1,KEY,21,() -> type(value));
            }
        }
    }

    private void addCharacters(LinearLayout keys,String characters,boolean uppercase) {
        for (int i=0; i<characters.length(); i++) {
            String lower = characters.substring(i,i+1);
            final String value = uppercase ? lower.toUpperCase(Locale.ROOT) : lower;
            key(keys,value,value,1,KEY,20,() -> type(value));
        }
    }

    private void language() {
        language = (language+1)%LANGUAGES.length;
        emoji=false;
        CatView.prefs(this).edit().putInt("keyboard_language",language).apply();
        render();
    }

    private LinearLayout row(int height) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        controls.addView(row,new LinearLayout.LayoutParams(-1,dp(height)));
        return row;
    }

    private void key(LinearLayout row,String label,String description,float weight,int background,int size,Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setContentDescription(description);
        b.setTextColor(0xff302a42);
        b.setTextSize(size);
        b.setSingleLine(true);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(0,0,0,0);
        b.setStateListAnimator(null);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(background);
        shape.setCornerRadius(dp(9));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x333e2a72),shape,null));
        b.setOnTouchListener(this::gaze);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,-1,weight);
        params.setMargins(dp(2),dp(3),dp(2),dp(3));
        row.addView(b,params);
    }

    private boolean gaze(View view,MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN && !secret && surface.getWidth() > 0) {
            surface.getLocationOnScreen(location);
            float x = 2*(event.getRawX()-location[0])/surface.getWidth()-1;
            float y = 2*(event.getRawY()-location[1])/surface.getHeight()-0.45f;
            CatView.look(x,y);
        }
        return false;
    }

    private void type(String text) {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        if (shift && !emoji && !symbols && Character.isLetter(text.codePointAt(0))) { shift=false; render(); }
        if (connection.commitText(text,1) && !secret && text.length() == 1 && !emoji) CatView.keyboardKey(this,text.charAt(0));
    }

    private void paste() {
        InputConnection connection = getCurrentInputConnection();
        if (!secret && connection != null) connection.performContextMenuAction(android.R.id.paste);
    }

    private void backspace() {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        if (emoji || (!secret && connection.getSelectedText(0) != null)
            || !connection.deleteSurroundingTextInCodePoints(1,0)) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        }
    }

    private void enter() {
        if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        int ch = event.getUnicodeChar();
        if (!secret && event.getRepeatCount() == 0 && ch > 0 && ch <= Character.MAX_VALUE && !Character.isISOControl(ch)) CatView.keyboardKey(this,(char)ch);
        return super.onKeyDown(keyCode,event);
    }
}
