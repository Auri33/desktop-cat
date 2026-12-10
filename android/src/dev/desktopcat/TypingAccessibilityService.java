package dev.desktopcat;

import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.AccessibilityEvent;

public final class TypingAccessibilityService extends AccessibilityService {
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        switch (event.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED:
                CatView.externalInput(event.isPassword(),true);
                break;
            case AccessibilityEvent.TYPE_VIEW_FOCUSED:
                CatView.externalInput(event.isPassword(),false);
                break;
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                CatView.externalInput(false,false);
                break;
            default:
                break;
        }
    }

    @Override public void onInterrupt() {
        CatView.externalInput(false,false);
    }

    @Override public void onDestroy() {
        onInterrupt();
        super.onDestroy();
    }
}
