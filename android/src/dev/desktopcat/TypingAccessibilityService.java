package dev.desktopcat;

import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.InputMethod;
import android.annotation.TargetApi;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.inputmethod.SurroundingText;
import android.view.accessibility.AccessibilityEvent;

public final class TypingAccessibilityService extends AccessibilityService {
    private static final long TEXT_EVENT_GRACE_MS = 140;
    private long lastTextChange = -TEXT_EVENT_GRACE_MS;
    private int selectionWindow = -1;
    private int selectionLength = -1;
    private int caret = -1;
    private boolean passwordEditor;

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        switch (event.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_CLICKED:
                if (OverlayService.visible && !passwordEditor && !event.isPassword()) {
                    CatView.externalClick();
                }
                break;
            case AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED:
                lastTextChange = SystemClock.uptimeMillis();
                CatView.externalInput(TypingAccessibilityService.this,passwordEditor || event.isPassword(),true);
                break;
            case AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED:
                selectionChanged(event);
                break;
            case AccessibilityEvent.TYPE_VIEW_FOCUSED:
                resetSelection();
                CatView.externalInput(TypingAccessibilityService.this,passwordEditor || event.isPassword(),false);
                break;
            default:
                break;
        }
    }

    private void selectionChanged(AccessibilityEvent event) {
        if (passwordEditor || event.isPassword()) {
            resetSelection();
            CatView.externalInput(TypingAccessibilityService.this,true,false);
            return;
        }
        int position = event.getFromIndex();
        if (position < 0 || position != event.getToIndex()) {
            resetSelection();
            return;
        }
        int length = event.getItemCount();
        boolean sameWindow = selectionWindow == event.getWindowId() && caret >= 0;
        // Some web controls report caret changes but omit the text-change event.
        boolean changed = sameWindow && (length >= 0 && selectionLength >= 0
            ? length != selectionLength : position != caret);
        selectionWindow = event.getWindowId();
        selectionLength = length;
        caret = position;
        if (changed && SystemClock.uptimeMillis()-lastTextChange >= TEXT_EVENT_GRACE_MS) {
            CatView.externalInput(TypingAccessibilityService.this,false,true);
        }
    }

    @TargetApi(33)
    @Override public InputMethod onCreateInputMethod() {
        return new InputMethod(this) {
            private final Handler main = new Handler(Looper.getMainLooper());
            private boolean mayReadLetter, readingLetter;
            private int editorGeneration;
            private int latestCaret;

            private void readLetter(int position) {
                if (readingLetter || !mayReadLetter || !CatView.canSpeakExternal()
                    || !LetterSpeech.enabled(TypingAccessibilityService.this)) return;
                AccessibilityInputConnection connection = getCurrentInputConnection();
                if (connection == null) return;
                readingLetter = true;
                int generation = editorGeneration;
                new Thread(() -> {
                    char letter = 0;
                    try {
                        SurroundingText text = connection.getSurroundingText(1,0,0);
                        if (text != null && text.getOffset() >= 0 && text.getSelectionStart() == 1
                            && text.getSelectionEnd() == 1 && text.getText().length() == 1
                            && text.getOffset()+1 == position) {
                            letter = text.getText().charAt(0);
                        }
                    } catch (RuntimeException ignored) {
                        // The editor can disconnect while a selection update is in flight.
                    } finally {
                        final char result = letter;
                        main.post(() -> {
                            readingLetter = false;
                            if (result != 0 && editorGeneration == generation && latestCaret == position &&
                                mayReadLetter && CatView.canSpeakExternal()) {
                                InputMethodManager manager = getSystemService(InputMethodManager.class);
                                InputMethodSubtype subtype = manager == null ? null : manager.getCurrentInputMethodSubtype();
                                String locale = subtype == null ? "" : subtype.getLanguageTag();
                                if (locale.isEmpty() && subtype != null) locale = subtype.getLocale().replace('_','-');
                                String language = java.util.Locale.forLanguageTag(locale).getLanguage();
                                LetterSpeech.speak(TypingAccessibilityService.this,result,language);
                            }
                        });
                    }
                },"desktop-cat-letter").start();
            }
            @Override public void onStartInput(EditorInfo editor,boolean restarting) {
                super.onStartInput(editor,restarting);
                int type = editor.inputType & InputType.TYPE_MASK_CLASS;
                int variant = editor.inputType & InputType.TYPE_MASK_VARIATION;
                passwordEditor = (type == InputType.TYPE_CLASS_TEXT && (
                    variant == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                    (type == InputType.TYPE_CLASS_NUMBER && variant == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                editorGeneration++;
                mayReadLetter = !passwordEditor && type == InputType.TYPE_CLASS_TEXT
                    && (editor.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) == 0;
                resetSelection();
                CatView.externalInput(TypingAccessibilityService.this,passwordEditor,false);
            }

            @Override public void onUpdateSelection(int oldStart,int oldEnd,int start,int end,
                int composingStart,int composingEnd) {
                latestCaret = start;
                if (oldStart >= 0 && oldStart == oldEnd && start == end && start == oldStart+1) {
                    readLetter(start);
                }
                if (!passwordEditor && start >= 0 && start == end && start != oldStart &&
                    SystemClock.uptimeMillis()-lastTextChange >= TEXT_EVENT_GRACE_MS) {
                    CatView.externalInput(TypingAccessibilityService.this,false,true);
                }
            }

            @Override public void onFinishInput() {
                super.onFinishInput();
                editorGeneration++;
                mayReadLetter = false;
                passwordEditor = false;
                resetSelection();
                CatView.externalInput(TypingAccessibilityService.this,false,false);
            }
        };
    }

    private void resetSelection() {
        selectionWindow = selectionLength = caret = -1;
    }

    @Override public void onInterrupt() {
        resetSelection();
        CatView.externalInput(TypingAccessibilityService.this,false,false);
    }

    @Override public void onDestroy() {
        onInterrupt();
        super.onDestroy();
    }
}
