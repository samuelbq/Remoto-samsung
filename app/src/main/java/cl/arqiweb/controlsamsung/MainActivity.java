package cl.arqiweb.controlsamsung;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Control remoto infrarrojo para televisores Samsung (protocolo Samsung32, 38 kHz).
 */
public class MainActivity extends Activity {

    private static final int FREQ = 38000;

    // Códigos Samsung32 (MSB primero)
    private static final long POWER  = 0xE0E040BFL;
    private static final long SOURCE = 0xE0E0807FL;
    private static final long HOME   = 0xE0E09E61L; // Smart Hub
    private static final long BACK   = 0xE0E01AE5L; // Return
    private static final long EXIT   = 0xE0E0B44BL;
    private static final long MENU   = 0xE0E058A7L;
    private static final long INFO   = 0xE0E0F807L;
    private static final long GUIDE  = 0xE0E0F20DL;
    private static final long UP     = 0xE0E006F9L;
    private static final long DOWN   = 0xE0E08679L;
    private static final long LEFT   = 0xE0E0A659L;
    private static final long RIGHT  = 0xE0E046B9L;
    private static final long OK     = 0xE0E016E9L;
    private static final long VOL_UP = 0xE0E0E01FL;
    private static final long VOL_DN = 0xE0E0D02FL;
    private static final long MUTE   = 0xE0E0F00FL;
    private static final long CH_UP  = 0xE0E048B7L;
    private static final long CH_DN  = 0xE0E008F7L;
    private static final long[] NUMS = {
            0xE0E08877L, 0xE0E020DFL, 0xE0E0A05FL, 0xE0E0609FL, 0xE0E010EFL,
            0xE0E0906FL, 0xE0E050AFL, 0xE0E030CFL, 0xE0E0B04FL, 0xE0E0708FL
    };

    private static final int BG = Color.parseColor("#121418");
    private static final int KEY = Color.parseColor("#2A2E36");
    private static final int KEY_DARK = Color.parseColor("#1E2128");
    private static final int RED = Color.parseColor("#C62828");
    private static final int BLUE = Color.parseColor("#1565C0");

    private ConsumerIrManager ir;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private float dp;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        ir = (ConsumerIrManager) getSystemService(CONSUMER_IR_SERVICE);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = px(16);
        root.setPadding(pad, px(24), pad, px(24));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Control Samsung");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, px(12));
        root.addView(title);

        if (ir == null || !ir.hasIrEmitter()) {
            TextView warn = new TextView(this);
            warn.setText("No se detectó emisor infrarrojo en este celular.");
            warn.setTextColor(Color.parseColor("#FF8A80"));
            warn.setGravity(Gravity.CENTER);
            warn.setPadding(0, 0, 0, px(12));
            root.addView(warn);
        }

        root.addView(row(
                key("⏻", POWER, false, RED),
                key("Source", SOURCE, false, KEY),
                key("Mute", MUTE, false, KEY)));
        root.addView(row(
                key("⌂ Home", HOME, false, BLUE),
                key("Menú", MENU, false, KEY),
                key("Info", INFO, false, KEY)));

        root.addView(gap(10));
        root.addView(row(spacer(), key("▲", UP, true, KEY), spacer()));
        root.addView(row(key("◀", LEFT, true, KEY), key("OK", OK, false, BLUE), key("▶", RIGHT, true, KEY)));
        root.addView(row(spacer(), key("▼", DOWN, true, KEY), spacer()));
        root.addView(gap(10));

        root.addView(row(
                key("↩ Volver", BACK, false, BLUE),
                key("Salir", EXIT, false, KEY),
                key("Guía", GUIDE, false, KEY)));

        root.addView(gap(10));
        root.addView(row(key("Vol +", VOL_UP, true, KEY), key("Canal +", CH_UP, true, KEY)));
        root.addView(row(key("Vol −", VOL_DN, true, KEY), key("Canal −", CH_DN, true, KEY)));

        root.addView(gap(14));
        root.addView(row(key("1", NUMS[1], false, KEY_DARK), key("2", NUMS[2], false, KEY_DARK), key("3", NUMS[3], false, KEY_DARK)));
        root.addView(row(key("4", NUMS[4], false, KEY_DARK), key("5", NUMS[5], false, KEY_DARK), key("6", NUMS[6], false, KEY_DARK)));
        root.addView(row(key("7", NUMS[7], false, KEY_DARK), key("8", NUMS[8], false, KEY_DARK), key("9", NUMS[9], false, KEY_DARK)));
        root.addView(row(spacer(), key("0", NUMS[0], false, KEY_DARK), spacer()));

        setContentView(scroll);
    }

    /** Patrón Samsung32: cabecera 4500/4500, bits 560/560 (0) o 560/1690 (1), bit de parada. */
    private static int[] samsungPattern(long code) {
        int[] p = new int[2 + 64 + 2];
        int i = 0;
        p[i++] = 4500;
        p[i++] = 4500;
        for (int b = 31; b >= 0; b--) {
            boolean one = ((code >> b) & 1L) == 1L;
            p[i++] = 560;
            p[i++] = one ? 1690 : 560;
        }
        p[i++] = 560;
        p[i] = 40000;
        return p;
    }

    private void send(long code) {
        if (ir == null || !ir.hasIrEmitter()) {
            Toast.makeText(this, "Sin emisor infrarrojo", Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            ir.transmit(FREQ, samsungPattern(code));
        } catch (Exception e) {
            Toast.makeText(this, "Error al enviar: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private View key(String label, final long code, final boolean repeat, int color) {
        final TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(64));
        final GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(16));
        b.setBackground(bg);
        final int normal = color;

        final Runnable repeater = new Runnable() {
            @Override
            public void run() {
                send(code);
                handler.postDelayed(this, 120);
            }
        };

        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        bg.setColor(Color.parseColor("#4A5060"));
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        send(code);
                        if (repeat) handler.postDelayed(repeater, 450);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        bg.setColor(normal);
                        handler.removeCallbacks(repeater);
                        return true;
                }
                return true;
            }
        });
        return b;
    }

    private View spacer() {
        return new View(this);
    }

    private View gap(int heightDp) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, px(heightDp)));
        return v;
    }

    private LinearLayout row(View... views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        for (View v : views) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(64), 1f);
            int m = px(5);
            lp.setMargins(m, m, m, m);
            r.addView(v, lp);
        }
        return r;
    }

    private int px(int value) {
        return Math.round(value * dp);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacksAndMessages(null);
    }
}
