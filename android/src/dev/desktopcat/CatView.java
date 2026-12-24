package dev.desktopcat;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;

final class CatView extends View {

    static final int RADIO_COAT = 19;
    private static final int WALL_E_COAT = 20;
    private static final int GIZMO_COAT = 21;
    private static final int CHIP_COAT = 23;
    private static final int PIKACHU_COAT = 26;
    private static final int FROG_CAT_COAT = 25;
    private static final int DALE_COAT = 24;
    private static final int EVE_COAT = 22;
    private static final int[][] COATS = {
        {0x323049,0x4c4563,0xceea89},{0x29232c,0x514150,0xffbd66},{0xd88745,0xffd294,0x769c63},
        {0xf9ead5,0xd98650,0xb5ca63},{0x798398,0xf5eddc,0xffc674},{0xc3cbd6,0xebf1f3,0x74c9a8},
        {0x9d816e,0xe9c9ae,0x8cceee},{0x7886a6,0xa9b8d5,0x8ddde8},{0xe6a692,0xffdcbd,0xa0c679},
        {0xe6c6a9,0x69505c,0x83c6fa},{0xf5eee9,0xd6c6d9,0x9dbdfc},{0x65443e,0xa17467,0xffcf78},
        {0x9284b1,0xc7b5d6,0xeed080},{0xbf624c,0xffdfb8,0xc7e186},{0x54867e,0xa8d4b8,0xffdb94}, {0xffd600,0xffb400,0xfff9df},
        {0x252731,0x4c4853,0xfff4e3},{0x246442,0x55a567,0xffd26a},{0xe8a68f,0xf3cbad,0xfffefd},{0x9e5e37,0xf3ddad,0xffc971},
        {0xc88821,0x7b7468,0x344954},{0xaa6646,0xf5e6d5,0x633c2d},{0xf2f8fd,0xb8cbdd,0x62dbff},
        {0x975830,0xffdbaa,0x493730},
        {0xbb743d,0xffe0b0,0xa63d38},
        {0xc1db4c,0xf6f5ef,0x287987},
        {0xffcf31,0xffdf55,0xe65a40}
    };
    private static Bitmap pikachu, frogCat, chip, dale, griffin, wallE, gizmo, eve;
    private static long activity = SystemClock.uptimeMillis();
    private static long typed;
    private static char active;
    private static boolean right;
    private static int language;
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
        Meows.prepare(context);
        setContentDescription("Кот на экране");
    }

    static boolean radioSelected(Context context) {
        return prefs(context).getInt("coat",0) == RADIO_COAT;
    }

    static boolean treeSelected(Context context) {
        return prefs(context).getInt("coat",0) == 17;
    }

    static boolean griffinSelected(Context context) {
        return prefs(context).getInt("coat",0) == 18;
    }

    static boolean wallESelected(Context context) {
        return prefs(context).getInt("coat",0) == WALL_E_COAT;
    }

    static boolean gizmoSelected(Context context) {
        return prefs(context).getInt("coat",0) == GIZMO_COAT;
    }

    static boolean chipSelected(Context context) {
        return prefs(context).getInt("coat",0) == CHIP_COAT;
    }

    static boolean pikachuSelected(Context context) {
        return prefs(context).getInt("coat",0) == PIKACHU_COAT;
    }

    static boolean frogCatSelected(Context context) {
        return prefs(context).getInt("coat",0) == FROG_CAT_COAT;
    }

    static boolean daleSelected(Context context) {
        return prefs(context).getInt("coat",0) == DALE_COAT;
    }

    static boolean eveSelected(Context context) {
        return prefs(context).getInt("coat",0) == EVE_COAT;
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("cat", Context.MODE_PRIVATE);
    }

    static void layout(int selectedLanguage, boolean showSymbols) {
        language = selectedLanguage;
        symbols = showSymbols;
        active = 0;
    }

    static void keyboardPrivacy(boolean visible,boolean hide) {
        ownKeyboard = visible;
        protectedField = hide;
        if (hide) LetterSpeech.stop();
        active = 0;
        typed = 0;
    }

    static void externalInput(Context context,boolean password,boolean changed) {
        externalProtected = password;
        if (password) LetterSpeech.stop();
        if (ownKeyboard) return;
        if (password || !changed) {
            active = 0;
            typed = 0;
        } else {
            key('\0');
            look(right ? 0.9f : -0.9f,1f);
            if (OverlayService.visible) Meows.key(context);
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

    static void keyboardKey(Context context,char ch) {
        key(ch);
        if (!protectedField && Character.isLetter(ch)) {
            Meows.key(context);
            LetterSpeech.speak(context,ch,CatKeyboard.LANGUAGES[language]);
        }
    }

    static boolean canSpeakExternal() {
        return !ownKeyboard && !externalProtected && OverlayService.visible;
    }

    private static void key(char ch) {
        activity = SystemClock.uptimeMillis();
        if (ownKeyboard ? protectedField : externalProtected) return;
        typed = activity;
        active = Character.toUpperCase(ch);
        right = !right;
    }

    void pet() {
        if (radioSelected(getContext())) RadioService.toggle(getContext());
        else Meows.tap(getContext());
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
        boolean rose = coat[0] == 0x252731;
        boolean tree = treeSelected(getContext());
        boolean robot = wallESelected(getContext());
        boolean mogwai = gizmoSelected(getContext());
        boolean chipCoat = chipSelected(getContext());
        boolean pikachuCoat = pikachuSelected(getContext());
        boolean frogCatCoat = frogCatSelected(getContext());
        boolean daleCoat = daleSelected(getContext());
        boolean hovering = eveSelected(getContext());
        boolean character = pikachuCoat || frogCatCoat || daleCoat || chipCoat || hovering || robot || mogwai || griffinSelected(getContext());
        int fur = coat[0], mark = coat[1], eye = coat[2];
        float dy = (float)Math.sin(t*2.7)*1.2f + (sleep ? 3 : 0);
        float tail = (float)Math.sin(t*2.4)*(sleep ? 2 : 5);
        if (radioSelected(getContext())) {
            drawRadio(c,t);
            c.restore();
            if (isShown()) postInvalidateDelayed(80);
            return;
        }
        if (tree) {
            drawTree(c,reach>0,right);
        } else if (robot) {
            boolean reacting = reach > 0 || pet;
            drawWallE(c,dy-(reacting ? 3f : 0f),lookX*glance,lookY*glance,
                sleep || privateMode,reacting);
        } else if (character) {
            if (pikachuCoat) {
                if (pikachu == null) pikachu = loadPortrait("pikachu/portrait.png");
                drawPortrait(c,dy,reach>0 || pet,pikachu);
            } else if (frogCatCoat) {
                if (frogCat == null) frogCat = loadPortrait("frog-cat/portrait.png");
                drawPortrait(c,dy,reach>0 || pet,frogCat);
            } else if (chipCoat || daleCoat) {
                Bitmap portrait;
                if (chipCoat) {
                    if (chip == null) chip = loadPortrait("chip/portrait.png");
                    portrait = chip;
                } else {
                    if (dale == null) dale = loadPortrait("dale/portrait.png");
                    portrait = dale;
                }
                drawPortrait(c,dy,reach>0 || pet,portrait);
            } else if (hovering) {
                if (eve == null) eve = loadPortrait("eve/portrait.png");
                drawPortrait(c,(float)Math.sin(t*2.8)*3f-4f,reach>0 || pet,eve);
            } else if (mogwai) {
                if (gizmo == null) gizmo = loadPortrait("gizmo/portrait.png");
                drawPortrait(c,dy,reach>0,gizmo);
            } else {
                if (griffin == null) griffin = loadPortrait("griffin/portrait.png");
                drawPortrait(c,dy,reach>0,griffin);
            }
        } else {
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
            if (rose) drawRose(c,85+dy);
        }
        color(0x363049);
        c.drawRoundRect(13,145,195,198,8,8,p);
        float keyX = right ? 130 : 75;
        float keyY = 162;
        String[] rows = symbols ? new String[]{"1234567890", "@#$%&*-+()", ".,!?/:;'=\"", ""} : new String[]{"1234567890",
            CatKeyboard.LETTER_ROWS[language][0].toUpperCase(java.util.Locale.ROOT),
            CatKeyboard.LETTER_ROWS[language][1].toUpperCase(java.util.Locale.ROOT),
            CatKeyboard.LETTER_ROWS[language][2].toUpperCase(java.util.Locale.ROOT)};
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
            if (tree || character) break;
            float x = 101+dir*23, y = 134;
            boolean tapped = (dir == 1) == right && reach > 0;
            float endX = tapped ? x+(keyX-x)*reach : x;
            float endY = tapped ? y+(keyY-y)*reach : y;
            curve(c,x,106,x,117,endX,126,endX,endY,16,fur);
            oval(c,endX,endY,13,11,mark);
        }
        p.setTextAlign(Paint.Align.CENTER);
        if (pet && !tree) {
            color(0xef88a4);
            p.setTextSize(17);
            c.drawText("♥",102,21,p);
        } else if (sleep && !tree) {
            color(0xa185bf);
            p.setTextSize(13);
            c.drawText("z",150,43,p);
            p.setTextSize(17);
            c.drawText("z",163,29,p);
        }
        c.restore();
        if (isShown()) postInvalidateDelayed(sleep ? 100 : 40);
    }
    private static final float[][] BULBS = {
        {88,61,101,65,114,65,127,60},
        {76,88,91,93,108,96,125,93,139,88},
        {63,114,82,121,100,125,118,125,136,121,151,115}
    };
    private static final int[] BULB_COLORS = {0xffc85d,0xff768c,0x83dcff,0xdbadff};
    private static final int[] DIM_BULB_COLORS = {0x8c7847,0x80566a,0x4b7986,0x745d82};

    private void drawTree(Canvas c,boolean flashing,boolean phase) {
        oval(c,108,140,105,12,0x1d4838);
        line(c,108,125,108,139,14,0x966347);
        branch(c,57,123,137,53,0x226349);
        branch(c,37,96,111,43,0x347e55);
        branch(c,21,70,79,32,0x51a76d);

        path.reset();
        for (int i=0; i<10; i++) {
            double angle = -Math.PI/2+i*Math.PI/5;
            float radius = i%2 == 0 ? 13 : 6;
            float x = 108+(float)Math.cos(angle)*radius;
            float y = 21+(float)Math.sin(angle)*radius;
            if (i == 0) path.moveTo(x,y);
            else path.lineTo(x,y);
        }
        path.close();
        color(0xffcf70);
        c.drawPath(path,p);

        int index = 0;
        for (float[] row : BULBS) {
            for (int i=2; i<row.length; i+=2) {
                line(c,row[i-2],row[i-1],row[i],row[i+1],1.6f,0x193e36);
            }
            for (int i=0; i<row.length; i+=2) {
                float x = row[i], y = row[i+1];
                int palette = index%BULB_COLORS.length;
                int bulb = BULB_COLORS[palette];
                boolean lit = flashing && (index%2 != 0) == phase;
                if (lit) oval(c,x,y,13,13,DIM_BULB_COLORS[palette]);
                oval(c,x,y,5.7f,5.7f,lit ? bulb : DIM_BULB_COLORS[palette]);
                if (lit) oval(c,x-0.6f,y-0.6f,2.5f,2.5f,0xfff8db);
                index++;
            }
        }
    }

    private void branch(Canvas c,float tip,float edge,float bottom,float width,int rgb) {
        path.reset();
        path.moveTo(108,tip);
        path.quadTo(108-width*0.35f,edge-12,108-width,edge);
        path.quadTo(84,bottom,108,bottom);
        path.quadTo(132,bottom,108+width,edge);
        path.quadTo(108+width*0.35f,edge-12,108,tip);
        path.close();
        color(rgb);
        c.drawPath(path,p);
    }

    private void drawRose(Canvas c,float mouth) {
        line(c,73,mouth+7,104,mouth,2.4f,0x61915a);
        line(c,104,mouth,153,mouth+7,2.4f,0x61915a);
        oval(c,136,mouth+11,13,5,0x5c8953);
        oval(c,146,mouth+4,12,5,0x427849);
        oval(c,156,mouth+7,21,19,0x8e2639);
        oval(c,151,mouth+4,12,13,0xdb475a);
        oval(c,160,mouth+2,12,12,0xc5354b);
        oval(c,162,mouth+9,12,12,0xe94e67);
        oval(c,155,mouth+7,10,9,0xaf2646);
        oval(c,156,mouth+5,5,4,0xf9768a);
    }
    private void drawWallE(Canvas canvas,float y,float gazeX,float gazeY,boolean closed,boolean reacting) {
        if (wallE == null) wallE = loadPortrait("wall-e/portrait.png");
        if (wallE == null) return;
        p.setFilterBitmap(true);
        canvas.drawBitmap(wallE,null,new RectF(0,y,208,y+150),p);
        float dx = gazeX*6f, dy = gazeY*4f;
        for (int x : new int[]{74,134}) {
            if (closed) {
                line(canvas,x-8,41+y,x+8,41+y,3f,0x151d27);
            } else {
                oval(canvas,x+dx,41+y+dy,16,16,0x111921);
                oval(canvas,x+dx-3,37+y+dy,5,5,0xc5e5e9);
            }
        }
        oval(canvas,123,98+y,7,4,reacting ? 0xb7f288 : 0x75814e);
    }

    private void drawPortrait(Canvas canvas,float y,boolean typing,Bitmap portrait) {
        if (portrait == null) return;
        float width = 151f*portrait.getWidth()/portrait.getHeight();
        p.setFilterBitmap(true);
        canvas.save();
        if (typing) canvas.rotate(right ? 3f : -3f,104,125);
        canvas.drawBitmap(portrait,null,new RectF(104-width/2,y,104+width/2,y+151f),p);
        canvas.restore();
    }

    private Bitmap loadPortrait(String asset) {
        try (InputStream input = getContext().getAssets().open(asset)) {
            Bitmap original = BitmapFactory.decodeStream(input);
            if (original == null) return null;
            int width = original.getWidth(), height = original.getHeight();
            int[] pixels = new int[width*height];
            original.getPixels(pixels,0,width,0,0,width,height);
            original.recycle();
            ArrayDeque<Integer> edge = new ArrayDeque<>();
            for (int x=0; x<width; x++) {
                edge.push(x);
                edge.push((height-1)*width+x);
            }
            for (int row=1; row<height-1; row++) {
                edge.push(row*width);
                edge.push(row*width+width-1);
            }
            while (!edge.isEmpty()) {
                int i = edge.pop();
                int rgb = pixels[i];
                if (Color.alpha(rgb) == 0 || Color.red(rgb) < 238 || Color.green(rgb) < 238 || Color.blue(rgb) < 238) continue;
                pixels[i] = 0;
                if (i%width > 0) edge.push(i-1);
                if (i%width+1 < width) edge.push(i+1);
                if (i >= width) edge.push(i-width);
                if (i+width < pixels.length) edge.push(i+width);
            }
            return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888);
        } catch (IOException ignored) {
            return null;
        }
    }
    private void drawRadio(Canvas c,float time) {
        path.reset();
        path.moveTo(41,87);
        path.lineTo(50,33);
        path.lineTo(158,33);
        path.lineTo(171,87);
        path.close();
        color(0x814322);
        c.drawPath(path,p);
        line(c,48,34,160,34,6,0xe4a45a);
        oval(c,104,79,90,19,0x282530);
        oval(c,104,79,30,8,0xae5242);
        color(0x9b5631);
        c.drawRoundRect(31,80,177,183,7,7,p);
        color(0xf0cd91);
        c.drawRoundRect(39,88,169,174,4,4,p);
        color(0xe9c487);
        c.drawRect(43,92,165,141,p);
        for (int y=98; y<=134; y+=6) line(c,47,y,161,y,1,0xc39561);
        color(0x37323b);
        c.drawRoundRect(44,144,164,164,3,3,p);
        for (int x : new int[]{57,151}) {
            oval(c,x,153,14,14,0x603e36);
            oval(c,x,153,10,10,0xffe6ad);
        }
        line(c,71,153,137,153,2,RadioService.playing ? 0xffcf70 : 0x806854);
        for (int i=0; i<5; i++) {
            float x=88+i*8;
            float height=RadioService.playing ? 5+(float)Math.abs(Math.sin(time*8+i))*14 : 4;
            line(c,x,154,x,154-height,2,0xffcb72);
        }
    }
}
