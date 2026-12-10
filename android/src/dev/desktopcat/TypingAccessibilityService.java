package dev.desktopcat;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.InputMethod;
import android.annotation.TargetApi;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;
import android.os.SystemClock;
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
                CatView.externalInput(passwordEditor || event.isPassword(),true);
                break;
            case AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED:
                selectionChanged(event);
                break;
            case AccessibilityEvent.TYPE_VIEW_FOCUSED:
                resetSelection();
                CatView.externalInput(passwordEditor || event.isPassword(),false);
                break;
            default:
                break;
        }
    }

    private void selectionChanged(AccessibilityEvent event) {
        if (passwordEditor || event.isPassword()) {
            resetSelection();
            CatView.externalInput(true,false);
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
            CatView.externalInput(false,true);
        }
    }

    @TargetApi(33)
    @Override public InputMethod onCreateInputMethod() {
        return new InputMethod(this) {
            @Override public void onStartInput(EditorInfo editor,boolean restarting) {
                super.onStartInput(editor,restarting);
                int type = editor.inputType & InputType.TYPE_MASK_CLASS;
                int variant = editor.inputType & InputType.TYPE_MASK_VARIATION;
                passwordEditor = (type == InputType.TYPE_CLASS_TEXT && (
                    variant == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variant == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variant == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                    (type == InputType.TYPE_CLASS_NUMBER && variant == InputType.TYPE_NUMBER_VARIATION_PASSWORD);
                resetSelection();
                CatView.externalInput(passwordEditor,false);
            }

            @Override public void onUpdateSelection(int oldStart,int oldEnd,int start,int end,
                int composingStart,int composingEnd) {
                if (!passwordEditor && start >= 0 && start == end && start != oldStart &&
                    SystemClock.uptimeMillis()-lastTextChange >= TEXT_EVENT_GRACE_MS) {
                    CatView.externalInput(false,true);
                }
            }

            @Override public void onFinishInput() {
                super.onFinishInput();
                passwordEditor = false;
                resetSelection();
                CatView.externalInput(false,false);
            }
        };
    }

    private void resetSelection() {
        selectionWindow = selectionLength = caret = -1;
    }

    @Override public void onInterrupt() {
        resetSelection();
        CatView.externalInput(false,false);
    }

    @Override public void onDestroy() {
        onInterrupt();
        super.onDestroy();
    }
}
