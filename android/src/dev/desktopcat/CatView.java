package dev.desktopcat;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

final class CatView extends View {
    private static final String[] EN = {"1234567890", "QWERTYUIOP", "ASDFGHJKL", "ZXCVBNM"};
    private static final String[] RU = {"1234567890", "ЙЦУКЕНГШЩЗХЪ", "ФЫВАПРОЛДЖЭ", "ЯЧСМИТЬБЮЁ"};
    static final String[] NAMES = {"Уголёк","Янтарь","Рыжик","Калико","Серый с белым","Серебро","Мокко",
        "Луна","Персик","Сиамский","Белоснежка","Шоколад","Лаванда","Лисёнок","Мята","Жёлтый кот в очках"};
    private static final int[][] COATS = {
        {0x323049,0x4c4563,0xceea89},{0x29232c,0x514150,0xffbd66},{0xd88745,0xffd294,0x769c63},
        {0xf9ead5,0xd98650,0xb5ca63},{0x798398,0xf5eddc,0xffc674},{0xc3cbd6,0xebf1f3,0x74c9a8},
        {0x9d816e,0xe9c9ae,0x8cceee},{0x7886a6,0xa9b8d5,0x8ddde8},{0xe6a692,0xffdcbd,0xa0c679},
        {0xe6c6a9,0x69505c,0x83c6fa},{0xf5eee9,0xd6c6d9,0x9dbdfc},{0x65443e,0xa17467,0xffcf78},
        {0x9284b1,0xc7b5d6,0xeed080},{0xbf624c,0xffdfb8,0xc7e186},{0x54867e,0xa8d4b8,0xffdb94}, {0xffd600,0xffb400,0xfff9df}
    };
    private static long activity = SystemClock.uptimeMillis();
    private static long typed;
    private static char active;
    private static boolean right;
    private static boolean russian = true;
    private static boolean symbols;
    private static boolean protectedField, externalProtected, ownKeyboard;
    private static float lookX, lookY;
    private static long looked;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private long petted;
    private final SharedPreferences prefs;
    private final boolean petBackground;

    CatView(Context context, boolean petBackground) {
        super(context);
        prefs = prefs(context);
        this.petBackground = petBackground;
        setContentDescription("Кот на экране");
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("cat", Context.MODE_PRIVATE);
    }

    static void layout(boolean ru, boolean showSymbols) {
        russian = ru;
        symbols = showSymbols;
        active = 0;
    }

    static void keyboardPrivacy(boolean visible,boolean hide) {
        ownKeyboard = visible;
        protectedField = hide;
        active = 0;
        typed = 0;
    }

    static void externalInput(boolean password,boolean changed) {
        externalProtected = password;
        if (ownKeyboard) return;
        if (password || !changed) {
            active = 0;
            typed = 0;
        } else {
            key('\0');
            look(right ? 0.9f : -0.9f,1f);
        }
    }

    static void externalClick() {
        if (!ownKeyboard && !externalProtected) look(0,0.7f);
    }

    static void look(float x,float y) {
        lookX = Math.max(-1,Math.min(1,x));
        lookY = Math.max(-1,Math.min(1,y));
        looked = activity = SystemClock.uptimeMillis();
    }

    static void key(char ch) {
        activity = SystemClock.uptimeMillis();
        if (ownKeyboard ? protectedField : externalProtected) return;
        typed = activity;
        active = Character.toUpperCase(ch);
        right = !right;
    }

    void pet() {
        petted = activity = SystemClock.uptimeMillis();
        invalidate();
    }

    private void color(int rgb) { p.setColor(0xff000000 | rgb); }
    private void oval(Canvas c, float x, float y, float w, float h, int rgb) {
        color(rgb);
        c.drawOval(x-w/2, y-h/2, x+w/2, y+h/2,p);
    }

    private void line(Canvas c, float x, float y, float x2, float y2, float width, int rgb) {
        color(rgb);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(x,y,x2,y2,p);
    }

    private void curve(Canvas c, float x, float y, float a, float b, float d, float e,
                       float x2, float y2, float width, int rgb) {
        path.reset();
        path.moveTo(x,y);
        path.cubicTo(a,b,d,e,x2,y2);
        color(rgb);
        p.setStrokeWidth(width);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStyle(Paint.Style.STROKE);
        c.drawPath(path,p);
        p.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        long now = SystemClock.uptimeMillis();
        float t = (now % 600_000) / 1000f;
        boolean sleep = now-activity > 35_000;
        float glance = Math.max(0,Math.min(1,(850-(now-looked))/410f));
        boolean pet = now-petted < 650;
        boolean privateMode = (ownKeyboard ? protectedField : externalProtected) || prefs.getBoolean("privacy",false);
        if (now-typed > 245 || privateMode) active = 0;
        float reach = privateMode || typed == 0 ? 0f : (float)Math.sqrt(Math.max(0, 1-(now-typed)/245f));
        final float side = Math.min(getWidth(), getHeight());
        if (petBackground && prefs.getBoolean("green",false)) c.drawColor(0xff00ff00);
        c.save();
        c.translate((getWidth()-side)/2, (getHeight()-side)/2);
        c.scale(side/208,side/208);
        int[] coat = COATS[prefs.getInt("coat",0)];
        boolean reader = coat[0] == 0xffd600;
        int fur = coat[0], mark = coat[1], eye = coat[2];
        float dy = (float)Math.sin(t*2.7)*1.2f + (sleep ? 3 : 0);
        float tail = (float)Math.sin(t*2.4)*(sleep ? 2 : 5);
        curve(c,131,125,170,141,157,94+tail,182,105+tail,16,fur);
        oval(c,181,105+tail,12,12,mark);
        oval(c,102,111,85,77,fur);
        oval(c,102,123,53,48,mark);
        for (int dir : new int[]{-1,1}) {
            float x = 101 + dir*38;
            path.reset();
            path.moveTo(x-dir*22,53+dy);
            path.quadTo(x+dir*6,7+dy,x+dir*8,34+dy);
            path.lineTo(x+dir*7,60+dy);
            path.close();
            color(fur);
            c.drawPath(path,p);
            oval(c,x-dir*2,38+dy,10,16,0xe8a4b4);
        }
        oval(c,101,68+dy,85,65,fur);
        oval(c,92,43+dy,7,10,mark);
        oval(c,102,42+dy,8,15,mark);
        oval(c,112,43+dy,7,10,mark);
        for (int dir : new int[]{-1,1}) {
            float x = 101 + dir*19;
            if (sleep || pet || privateMode || t%5.4f > 5.26f) {
                curve(c,x-8,69+dy,x-5,75+dy,x+5,75+dy,x+8,69+dy,2.4f,eye);
            } else {
                float horizontal = lookX*glance;
                float vertical = lookY*glance;
                oval(c,x+2*horizontal,68+dy+vertical,21,17,eye);
                float px = x + 7.5f*horizontal;
                float py = 68 + dy + 5*vertical;
                oval(c,px,py,8,10,0x282136);
                oval(c,px-1.6f,py-2.5f,3,3,0xffffee);
            }
            oval(c,x+5*dir,82+dy,12,6,0xd992a6);
            line(c,x+11*dir,79+dy,x+24*dir,76+dy,1.3f,0xa48ca4);
            line(c,x+11*dir,82+dy,x+24*dir,84+dy,1.3f,0xa48ca4);
        }
        if (reader) {
            int frame = 0x30292b;
            color(frame);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.8f);
            c.drawOval(67,57+dy,97,82+dy,p);
            c.drawOval(105,57+dy,135,82+dy,p);
            p.setStyle(Paint.Style.FILL);
            curve(c,97,68+dy,99,64+dy,103,64+dy,105,68+dy,2.6f,frame);
            line(c,67,68+dy,62,65+dy,2.6f,frame);
            line(c,135,68+dy,140,65+dy,2.6f,frame);
        }
        oval(c,101,80+dy,7,4,reader ? 0x9b591a : 0xf3a4b0);
        curve(c,94,87+dy,97,90+dy,98,87+dy,101,85+dy,1.4f,0xa48ca4);
        curve(c,101,85+dy,104,89+dy,106,89+dy,108,87+dy,1.4f,0xa48ca4);
        color(0x363049);
        c.drawRoundRect(13,145,195,198,8,8,p);
        float keyX = right ? 130 : 75;
        float keyY = 162;
        String[] rows = symbols ? new String[]{"1234567890", "@#$%&*-+()", ".,!?/:;'=\"", ""} : russian ? RU : EN;
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            float y = 152+r*10;
            for (int i = 0; i < row.length(); i++) {
                char ch = row.charAt(i);
                float x = 104 + (i-(row.length()-1)/2f)*13;
                boolean selected = ch == active;
                if (selected) { keyX=x; keyY=y; }
                color(selected ? 0xffaa67 : 0xffecd4);
                c.drawRoundRect(x-5.8f,y-3.5f,x+5.8f,y+4.5f,1,1,p);
                color(0x514053);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(6.6f);
                c.drawText(row,i,i+1,x,y+2.6f,p);
            }
        }
        color(active == ' ' ? 0xffaa67 : 0xffecd4);
        c.drawRoundRect(72,187,136,194,1,1,p);
        if (active == ' ') { keyX = 104; keyY = 191; }
        for (int dir : new int[]{-1,1}) {
            float x = 101+dir*23, y = 134;
            boolean tapped = (dir == 1) == right && reach > 0;
            float endX = tapped ? x+(keyX-x)*reach : x;
            float endY = tapped ? y+(keyY-y)*reach : y;
            curve(c,x,106,x,117,endX,126,endX,endY,16,fur);
            oval(c,endX,endY,13,11,mark);
        }
        p.setTextAlign(Paint.Align.CENTER);
        if (pet) {
            color(0xef88a4);
            p.setTextSize(17);
            c.drawText("♥",102,21,p);
        } else if (sleep) {
            color(0xa185bf);
            p.setTextSize(13);
            c.drawText("z",150,43,p);
            p.setTextSize(17);
            c.drawText("z",163,29,p);
        }
        c.restore();
        if (isShown()) postInvalidateDelayed(sleep ? 100 : 40);
    }
}
