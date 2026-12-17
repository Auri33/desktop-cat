package dev.desktopcat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;

public final class OverlayService extends Service {
    private static final String CHANNEL = "desktop_cat";
    private static final float[] OPACITY = {1f,0.8f,0.6f,0.4f,0.25f};
    static boolean visible;
    private WindowManager windows;
    private WindowManager.LayoutParams params;
    private CatView pet;
    private LinearLayout surface, radioButtons;
    private final SharedPreferences.OnSharedPreferenceChangeListener coatChanged = (prefs,key) -> {
        if ("coat".equals(key) && surface != null && surface.isAttachedToWindow()) show();
    };
    private float downX,downY;
    private int baseX,baseY;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        CatView.prefs(this).registerOnSharedPreferenceChangeListener(coatChanged);
    }

    @Override public int onStartCommand(Intent intent,int flags,int id) {
        if (intent != null && "stop".equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"Кот на экране",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this,0,new Intent(this,OverlayService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        startForeground(1,new Notification.Builder(this,CHANNEL)
            .setContentTitle("Кот поверх приложений").setSmallIcon(R.drawable.cat)
            .setOngoing(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,"Скрыть",stop).build())
            .build());
        if (!Settings.canDrawOverlays(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        try {
            show();
        } catch (SecurityException | WindowManager.BadTokenException e) {
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void show() {
        int[] sizes = {84,128,184};
        int size = Math.round(sizes[CatView.prefs(this).getInt("size",1)]*getResources().getDisplayMetrics().density);
        int transparency = CatView.prefs(this).getInt("transparency",0);
        float alpha = OPACITY[Math.max(0,Math.min(transparency,OPACITY.length-1))];
        boolean radio = CatView.radioSelected(this);
        int buttonsHeight = Math.round(48*getResources().getDisplayMetrics().density);
        if (pet != null) {
            params.alpha = alpha;
            params.width = size;
            params.height = size + (radio ? buttonsHeight : 0);
            pet.setLayoutParams(new LinearLayout.LayoutParams(-1,size));
            radioButtons.setVisibility(radio ? android.view.View.VISIBLE : android.view.View.GONE);
            move(params.x,params.y);
            return;
        }
        windows = getSystemService(WindowManager.class);
        params = new WindowManager.LayoutParams(size,size + (radio ? buttonsHeight : 0),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT);
        params.alpha = alpha;
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.x = Math.max(0,getResources().getDisplayMetrics().widthPixels-size-12);
        params.y = getResources().getDisplayMetrics().heightPixels/4;
        pet = new CatView(this,true);
        pet.setOnClickListener(view -> pet.pet());
        pet.setOnTouchListener((view,event) -> {
            switch(event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    if (view.getWidth() > 0 && view.getHeight() > 0) {
                        CatView.look(2*event.getX()/view.getWidth()-1,2*event.getY()/view.getHeight()-0.7f);
                    }
                    downX = event.getRawX();
                    downY = event.getRawY();
                    baseX = params.x;
                    baseY = params.y;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    move(baseX + Math.round(event.getRawX()-downX),baseY + Math.round(event.getRawY()-downY));
                    return true;
                case MotionEvent.ACTION_UP:
                    if (Math.abs(event.getRawX()-downX)+Math.abs(event.getRawY()-downY)<12) view.performClick();
                    return true;
                default:
                    return true;
            }
        });
        surface = new LinearLayout(this);
        surface.setOrientation(LinearLayout.VERTICAL);
        surface.addView(pet,new LinearLayout.LayoutParams(-1,size));
        radioButtons = new LinearLayout(this);
        radioButtons.setVisibility(radio ? android.view.View.VISIBLE : android.view.View.GONE);
        addRadioButton("▶",R.string.play_radio,() -> {
            if (!RadioService.active) RadioService.start(this);
        });
        addRadioButton("■",R.string.stop_radio,() -> RadioService.stop(this));
        surface.addView(radioButtons,new LinearLayout.LayoutParams(-1,buttonsHeight));
        windows.addView(surface,params);
        visible = true;
    }

    private void addRadioButton(String icon,int label,Runnable action) {
        Button button = new Button(this);
        button.setText(icon);
        button.setContentDescription(MainActivity.localizedContext(this).getString(label));
        button.setPadding(0,0,0,0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setOnClickListener(view -> action.run());
        radioButtons.addView(button,new LinearLayout.LayoutParams(0,-1,1));
    }

    private void move(int x,int y) {
        params.x = Math.max(0,Math.min(x,getResources().getDisplayMetrics().widthPixels-params.width));
        params.y = Math.max(0,Math.min(y,getResources().getDisplayMetrics().heightPixels-params.height));
        windows.updateViewLayout(surface,params);
    }

    @Override public void onDestroy() {
        CatView.prefs(this).unregisterOnSharedPreferenceChangeListener(coatChanged);
        if (surface != null && surface.isAttachedToWindow()) windows.removeView(surface);
        visible = false;
        super.onDestroy();
    }
}
