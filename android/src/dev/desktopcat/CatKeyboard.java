package dev.desktopcat;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.LinearLayout;
import java.util.Locale;

public final class CatKeyboard extends InputMethodService {
    private static final String[] EN = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
    private static final String[] RU = {"йцукенгшщзхъ", "фывапролджэ", "ячсмитьбюё"};
    private static final String[] SYMBOLS = {"1234567890", "@#$%&*-+()", ".,!?/:;'=\""};
    private LinearLayout surface;
    private CatView cat;
    private boolean russian, shift, symbols, secret;

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        SharedPreferences prefs = CatView.prefs(this);
        russian = prefs.getBoolean("russian",true);
        surface = new LinearLayout(this);
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.setPadding(dp(3),0,dp(3),dp(4));
        surface.setBackgroundColor(0xfff3ece7);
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
        CatView.privacy(secret);
        symbols = type == InputType.TYPE_CLASS_NUMBER || type == InputType.TYPE_CLASS_PHONE;
        shift = false;
        if (surface != null) render();
    }

    @Override public void onFinishInputView(boolean finishingInput) {
        super.onFinishInputView(finishingInput);
        secret = false;
        CatView.privacy(false);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void render() {
        surface.removeAllViews();
        CatView.layout(russian,symbols);
        cat = new CatView(this,true);
        int height = getResources().getConfiguration().orientation == 2 ? 68 : 120;
        surface.addView(cat,new LinearLayout.LayoutParams(-1,dp(height)));
        cat.setOnClickListener(v -> cat.pet());
        for (String text : symbols ? SYMBOLS : russian ? RU : EN) {
            LinearLayout row = row();
            for (int i=0; i<text.length(); i++) {
                String letter = text.substring(i,i+1);
                if (shift) letter = letter.toUpperCase(Locale.ROOT);
                final String value = letter;
                button(row,value,1,() -> type(value));
            }
        }
        LinearLayout row = row();
        button(row,symbols ? "АБВ" : "123",1,() -> { symbols=!symbols; render(); });
        button(row,shift ? "⇧●" : "⇧",0.85f,() -> { shift=!shift; render(); });
        button(row,russian ? "RU" : "EN",0.85f,() -> {
            russian=!russian;
            CatView.prefs(this).edit().putBoolean("russian",russian).apply();
            render();
        });
        button(row,"Пробел",2.5f,() -> type(" "));
        button(row,"⌫",0.95f,this::backspace);
        button(row,"↵",0.85f,this::enter);
        button(row,"⋯",0.75f,() -> ((InputMethodManager)getSystemService(Context.INPUT_METHOD_SERVICE)).showInputMethodPicker());
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        surface.addView(row,new LinearLayout.LayoutParams(-1,dp(43)));
        return row;
    }

    private void button(LinearLayout row, String label, float weight, Runnable action) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextColor(Color.rgb(49,44,65));
        b.setTextSize(15);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(0,0,0,0);
        b.setOnClickListener(v -> action.run());
        row.addView(b,new LinearLayout.LayoutParams(0,-1,weight));
    }

    private void type(String text) {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        if (shift) { shift=false; render(); }
        if (connection.commitText(text,1) && !secret) CatView.key(text.charAt(0));
    }

    private void backspace() {
        InputConnection connection = getCurrentInputConnection();
        if (connection == null) return;
        if (!connection.deleteSurroundingTextInCodePoints(1,0)) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL);
        if (!secret) CatView.key('\0');
    }

    private void enter() {
        if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER);
        if (!secret) CatView.key('\0');
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        int ch = event.getUnicodeChar();
        if (!secret && ch > 0 && ch <= Character.MAX_VALUE && !Character.isISOControl(ch)) {
            CatView.key((char)ch);
        }
        return super.onKeyDown(keyCode,event);
    }
}

