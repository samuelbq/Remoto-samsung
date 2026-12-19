package cl.arqiweb.controlsamsung;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * App Control Receptor: control del receptor 5.1 genérico (misma placa que el Pyle PT694BT).
 * Protocolo NEC a 38 kHz. Como los códigos no están publicados, la pantalla
 * incluye un escáner: envía códigos uno a uno y el usuario marca cuál hizo
 * reaccionar al receptor, para asignarlo a un botón.
 *
 * Cada código se guarda como (dirección de 16 bits << 8) | comando.
 * Dirección estándar NEC: byte bajo = dirección, byte alto = su complemento.
 */
public class ReceptorActivity extends Activity {

    private static final int FREQ = 38000;

    private static final int BG = Color.parseColor("#121418");
    private static final int CARD = Color.parseColor("#1B1E24");
    private static final int KEY = Color.parseColor("#2A2E36");
    private static final int KEY_OFF = Color.parseColor("#1A1C21");
    private static final int RED = Color.parseColor("#C62828");
    private static final int BLUE = Color.parseColor("#1565C0");
    private static final int GREEN = Color.parseColor("#2E7D32");
    private static final int ORANGE = Color.parseColor("#E65100");
    private static final int GREY_TXT = Color.parseColor("#5C6270");

    /** id, etiqueta, ¿se repite al mantener presionado? (1 = sí) */
    private static final String[][] BUTTONS = {
            {"power", "⏻", "0"}, {"mute", "MUTE", "0"},
            {"digital", "DIGITAL INPUT", "0"}, {"analog", "ANALOG INPUT", "0"}, {"loudon", "LOUD ON", "0"},
            {"ch51", "5.1 CH", "0"}, {"ch21", "2.1 CH", "0"}, {"loudoff", "LOUD OFF", "0"},
            {"bassup", "BASS +", "1"}, {"trebup", "TREBLE +", "1"}, {"hifi", "HI-FI", "0"},
            {"bassdn", "BASS −", "1"}, {"trebdn", "TREBLE −", "1"}, {"reset", "RESET", "0"},
            {"slup", "SL VOL +", "1"}, {"cenup", "CENT VOL +", "1"}, {"srup", "SR VOL +", "1"},
            {"sldn", "SL VOL −", "1"}, {"cendn", "CENT VOL −", "1"}, {"srdn", "SR VOL −", "1"},
            {"swdn", "SW VOL −", "1"}, {"volup", "MAIN VOL +", "1"}, {"swup", "SW VOL +", "1"},
            {"left", "LEFT", "1"}, {"bt", "BT", "0"}, {"right", "RIGHT", "1"},
            {"arcon", "ARC ON", "0"}, {"voldn", "MAIN VOL −", "1"}, {"arcoff", "ARC OFF", "0"},
            {"prev", "⏮", "0"}, {"play", "⏯", "0"}, {"stop", "⏹", "0"}, {"next", "⏭", "0"},
            {"tunedn", "TUNE −", "1"}, {"tuneup", "TUNE +", "1"}, {"chdn", "CH −", "0"}, {"chup", "CH +", "0"},
            {"micdn", "MIC VOL −", "1"}, {"micup", "MIC VOL +", "1"}, {"memory", "MEMORY", "0"}, {"auto", "AUTO", "0"},
            {"echodn", "ECHO −", "1"}, {"echoup", "ECHO +", "1"}, {"delaydn", "DELAY −", "1"}, {"delayup", "DELAY +", "1"},
    };

    /** Disposición igual al control físico. */
    private static final String[][] LAYOUT = {
            {"power", "", "mute"},
            {"digital", "analog", "loudon"},
            {"ch51", "ch21", "loudoff"},
            {"bassup", "trebup", "hifi"},
            {"bassdn", "trebdn", "reset"},
            {"slup", "cenup", "srup"},
            {"sldn", "cendn", "srdn"},
            {"swdn", "volup", "swup"},
            {"left", "bt", "right"},
            {"arcon", "voldn", "arcoff"},
            {"prev", "play", "stop", "next"},
            {"tunedn", "tuneup", "chdn", "chup"},
            {"micdn", "micup", "memory", "auto"},
            {"echodn", "echoup", "delaydn", "delayup"},
    };

    /** Direcciones estándar NEC: primero las más usadas en equipos chinos, luego el resto. */
    private static final int[] ADDR_ORDER = buildAddrOrder();

    private static final int[] SPEEDS = {600, 350, 200};
    private static final String[] SPEED_NAMES = {"Lenta", "Normal", "Rápida"};

    private ConsumerIrManager ir;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private float dp;
    private SharedPreferences prefs;

    private final Map<String, String> labels = new HashMap<>();
    private final Map<String, TextView> keyViews = new HashMap<>();
    private final Map<String, Integer> keyColors = new HashMap<>();
    private boolean editMode = false;
    private TextView summary;

    // Escáner
    private int scanAi;        // índice en ADDR_ORDER
    private int scanCmd;       // próximo comando a enviar
    private int lockAddr;      // dirección de 16 bits fijada, -1 = ninguna
    private int lastAddr = -1; // último código enviado
    private int lastCmd = -1;
    private boolean scanning = false;
    private int speedIdx = 1;
    private TextView scanInfo;
    private TextView scanBig;
    private TextView scanToggle;
    private TextView speedBtn;
    private TextView lockBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("receptor", MODE_PRIVATE);
        ir = (ConsumerIrManager) getSystemService(CONSUMER_IR_SERVICE);
        for (String[] b : BUTTONS) labels.put(b[0], b[1]);

        scanAi = clamp(prefs.getInt("scan_ai", 0), 0, ADDR_ORDER.length - 1);
        scanCmd = clamp(prefs.getInt("scan_cmd", 0), 0, 255);
        lockAddr = prefs.getInt("lock_addr", -1);
        speedIdx = clamp(prefs.getInt("speed", 1), 0, SPEEDS.length - 1);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(px(16), px(24), px(16), px(24));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Receptor 5.1");
        title.setTextColor(Color.WHITE);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, 0, 0, px(4));
        root.addView(title);

        if (ir == null || !ir.hasIrEmitter()) {
            root.addView(note("No se detectó emisor infrarrojo en este celular.", "#FF8A80"));
        }

        summary = note("", "#9AA0AC");
        summary.setGravity(Gravity.CENTER);
        root.addView(summary);

        Switch edit = new Switch(this);
        edit.setText("Modo edición (toca un botón para escribir o borrar su código)");
        edit.setTextColor(Color.WHITE);
        edit.setTextSize(14);
        edit.setPadding(px(8), px(8), px(8), px(8));
        edit.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                editMode = checked;
            }
        });
        root.addView(edit);

        // ---- Control ----
        for (String[] r : LAYOUT) {
            View[] views = new View[r.length];
            for (int i = 0; i < r.length; i++) {
                views[i] = r[i].isEmpty() ? new View(this) : key(r[i]);
            }
            root.addView(row(views));
        }
        refreshKeys();

        // ---- Escáner ----
        root.addView(gap(18));
        TextView st = new TextView(this);
        st.setText("🔎 Escáner de códigos");
        st.setTextColor(Color.WHITE);
        st.setTextSize(18);
        st.setTypeface(Typeface.DEFAULT_BOLD);
        st.setPadding(px(6), px(6), px(6), px(4));
        root.addView(st);
        root.addView(note(
                "1. Baja el volumen y apunta el celular al receptor encendido.\n"
                        + "2. Toca ▶ Escanear y mira la pantalla del receptor.\n"
                        + "3. Cuando reaccione (cambia algo en la pantalla), toca ⏸ ¡Reaccionó!\n"
                        + "4. Usa ◀ / ▶ para reenviar los códigos anteriores y encontrar el exacto.\n"
                        + "5. Toca \"Asignar a botón\". Al primer acierto la dirección queda fijada y el resto se encuentra mucho más rápido.\n"
                        + "Ojo: el escáner puede tocar RESET (vuelve los niveles de fábrica) o apagar el equipo. Si se apaga, enciéndelo y sigue.",
                "#9AA0AC"));

        scanBig = new TextView(this);
        scanBig.setTextColor(Color.WHITE);
        scanBig.setTextSize(26);
        scanBig.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        scanBig.setGravity(Gravity.CENTER);
        scanBig.setBackground(rounded(CARD));
        scanBig.setPadding(px(8), px(14), px(8), px(14));
        LinearLayout.LayoutParams bigLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bigLp.setMargins(px(5), px(8), px(5), px(4));
        root.addView(scanBig, bigLp);

        scanInfo = note("", "#9AA0AC");
        scanInfo.setGravity(Gravity.CENTER);
        root.addView(scanInfo);

        scanToggle = action("▶ Escanear", GREEN, new Runnable() {
            @Override
            public void run() {
                if (scanning) pauseScan();
                else startScan();
            }
        });
        root.addView(row(scanToggle));

        root.addView(row(
                action("◀ Anterior", KEY, new Runnable() {
                    @Override
                    public void run() {
                        step(-1);
                    }
                }),
                action("Reenviar", KEY, new Runnable() {
                    @Override
                    public void run() {
                        step(0);
                    }
                }),
                action("Siguiente ▶", KEY, new Runnable() {
                    @Override
                    public void run() {
                        step(1);
                    }
                })));

        root.addView(row(action("Asignar a botón", BLUE, new Runnable() {
            @Override
            public void run() {
                assignLast();
            }
        })));

        speedBtn = action("", KEY, new Runnable() {
            @Override
            public void run() {
                speedIdx = (speedIdx + 1) % SPEEDS.length;
                prefs.edit().putInt("speed", speedIdx).apply();
                updateScanUi();
            }
        });
        lockBtn = action("", KEY, new Runnable() {
            @Override
            public void run() {
                toggleLock();
            }
        });
        root.addView(row(speedBtn, lockBtn));

        root.addView(row(
                action("◀ Dirección", KEY, new Runnable() {
                    @Override
                    public void run() {
                        changeAddr(-1);
                    }
                }),
                action("Dirección ▶", KEY, new Runnable() {
                    @Override
                    public void run() {
                        changeAddr(1);
                    }
                })));

        root.addView(row(
                action("Probar código", KEY, new Runnable() {
                    @Override
                    public void run() {
                        manualTest();
                    }
                }),
                action("📋 Copiar códigos", KEY, new Runnable() {
                    @Override
                    public void run() {
                        copyCodes();
                    }
                })));

        root.addView(row(action("Reiniciar escáner", KEY_OFF, new Runnable() {
            @Override
            public void run() {
                confirm("¿Volver el escáner al inicio? Los códigos ya asignados se mantienen.", new Runnable() {
                    @Override
                    public void run() {
                        pauseScan();
                        scanAi = 0;
                        scanCmd = 0;
                        lastAddr = -1;
                        lastCmd = -1;
                        saveScan();
                        updateScanUi();
                    }
                });
            }
        })));

        updateScanUi();
        setContentView(scroll);
    }

    @Override
    protected void onStop() {
        super.onStop();
        pauseScan();
        handler.removeCallbacksAndMessages(null);
    }

    // ===================== Códigos guardados =====================

    private int getCode(String id) {
        return prefs.getInt("b_" + id, -1);
    }

    private void setCode(String id, int addr, int cmd) {
        prefs.edit().putInt("b_" + id, (addr << 8) | (cmd & 0xFF)).apply();
        refreshKeys();
    }

    private void clearCode(String id) {
        prefs.edit().remove("b_" + id).apply();
        refreshKeys();
    }

    private void refreshKeys() {
        int n = 0;
        for (Map.Entry<String, TextView> e : keyViews.entrySet()) {
            boolean has = getCode(e.getKey()) >= 0;
            if (has) n++;
            TextView v = e.getValue();
            v.setTextColor(has ? Color.WHITE : GREY_TXT);
            ((GradientDrawable) v.getBackground()).setColor(has ? keyColors.get(e.getKey()) : KEY_OFF);
        }
        String s = n + " de " + BUTTONS.length + " botones con código";
        if (lockAddr >= 0) s += " · dirección " + fmtAddr(lockAddr);
        if (summary != null) summary.setText(s);
    }

    // ===================== Escáner =====================

    private int scanAddr() {
        return lockAddr >= 0 ? lockAddr : stdAddr(ADDR_ORDER[scanAi]);
    }

    private void startScan() {
        if (ir == null || !ir.hasIrEmitter()) {
            toast("Sin emisor infrarrojo");
            return;
        }
        scanning = true;
        updateScanUi();
        handler.post(scanTick);
    }

    private void pauseScan() {
        if (!scanning) return;
        scanning = false;
        handler.removeCallbacks(scanTick);
        updateScanUi();
    }

    private final Runnable scanTick = new Runnable() {
        @Override
        public void run() {
            if (!scanning) return;
            int addr = scanAddr();
            sendNec(addr, scanCmd);
            lastAddr = addr;
            lastCmd = scanCmd;
            scanCmd++;
            if (scanCmd > 255) {
                scanCmd = 0;
                if (lockAddr >= 0) {
                    scanning = false;
                    toast("Vuelta completa en esta dirección");
                } else if (scanAi < ADDR_ORDER.length - 1) {
                    scanAi++;
                } else {
                    scanning = false;
                    toast("Se probaron todas las direcciones estándar");
                }
            }
            saveScan();
            updateScanUi();
            if (scanning) handler.postDelayed(this, SPEEDS[speedIdx]);
        }
    };

    /** dir = -1 anterior, 0 reenviar, 1 siguiente (siempre dentro de la misma dirección). */
    private void step(int dir) {
        pauseScan();
        if (lastAddr < 0) {
            lastAddr = scanAddr();
            lastCmd = scanCmd;
        } else {
            lastCmd = (lastCmd + dir + 256) % 256;
        }
        sendNec(lastAddr, lastCmd);
        // Al reanudar, el escáner sigue desde el código siguiente al último enviado.
        scanCmd = (lastCmd + 1) % 256;
        saveScan();
        updateScanUi();
    }

    private void changeAddr(int dir) {
        pauseScan();
        if (lockAddr >= 0) {
            toast("La dirección está fijada. Tócala para soltarla primero.");
            return;
        }
        scanAi = (scanAi + dir + ADDR_ORDER.length) % ADDR_ORDER.length;
        scanCmd = 0;
        lastAddr = -1;
        lastCmd = -1;
        saveScan();
        updateScanUi();
    }

    private void toggleLock() {
        pauseScan();
        if (lockAddr >= 0) {
            lockAddr = -1;
            toast("Dirección liberada");
        } else {
            lockAddr = lastAddr >= 0 ? lastAddr : scanAddr();
            toast("Dirección fijada en " + fmtAddr(lockAddr));
        }
        prefs.edit().putInt("lock_addr", lockAddr).apply();
        refreshKeys();
        updateScanUi();
    }

    private void assignLast() {
        pauseScan();
        if (lastAddr < 0) {
            toast("Primero envía un código (Escanear, ◀, Reenviar o ▶)");
            return;
        }
        final int addr = lastAddr;
        final int cmd = lastCmd;
        final String[] items = new String[BUTTONS.length];
        for (int i = 0; i < BUTTONS.length; i++) {
            items[i] = BUTTONS[i][1] + (getCode(BUTTONS[i][0]) >= 0 ? "   ✓" : "");
        }
        new AlertDialog.Builder(this)
                .setTitle("¿Qué hizo " + fmtAddr(addr) + " / " + hex2(cmd) + "?")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        setCode(BUTTONS[which][0], addr, cmd);
                        if (lockAddr < 0) {
                            lockAddr = addr;
                            prefs.edit().putInt("lock_addr", lockAddr).apply();
                            toast("Guardado. Dirección fijada en " + fmtAddr(addr));
                        } else {
                            toast("Guardado en " + BUTTONS[which][1]);
                        }
                        refreshKeys();
                        updateScanUi();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void saveScan() {
        prefs.edit().putInt("scan_ai", scanAi).putInt("scan_cmd", scanCmd).apply();
    }

    private void updateScanUi() {
        if (scanBig == null) return;
        if (lastAddr >= 0) {
            scanBig.setText(fmtAddr(lastAddr) + "  " + hex2(lastCmd));
        } else {
            scanBig.setText(fmtAddr(scanAddr()) + "  " + hex2(scanCmd));
        }
        String where = lockAddr >= 0
                ? "Dirección fijada " + fmtAddr(lockAddr)
                : "Dirección " + (scanAi + 1) + " de " + ADDR_ORDER.length + " (" + fmtAddr(scanAddr()) + ")";
        String what = lastAddr >= 0 ? "Último enviado: código " + (lastCmd + 1) + " de 256" : "Próximo: código " + (scanCmd + 1) + " de 256";
        scanInfo.setText(where + "\n" + what);
        scanToggle.setText(scanning ? "⏸ ¡Reaccionó! / Pausa" : "▶ Escanear");
        ((GradientDrawable) scanToggle.getBackground()).setColor(scanning ? ORANGE : GREEN);
        speedBtn.setText("Velocidad: " + SPEED_NAMES[speedIdx]);
        lockBtn.setText(lockAddr >= 0 ? "🔒 Soltar dirección" : "🔓 Fijar dirección");
    }

    // ===================== Edición manual =====================

    private void editKey(final String id) {
        int code = getCode(id);
        int addr = code >= 0 ? (code >> 8) : (lockAddr >= 0 ? lockAddr : -1);
        final EditText addrField = hexField(addr >= 0 ? addrText(addr) : "", "Dirección (2 o 4 dígitos hex)");
        final EditText cmdField = hexField(code >= 0 ? String.format(Locale.ROOT, "%02X", code & 0xFF) : "", "Comando (2 dígitos hex)");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(8), px(20), 0);
        box.addView(addrField);
        box.addView(cmdField);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(labels.get(id))
                .setView(box)
                .setPositiveButton("Guardar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int a = parseAddr(addrField.getText().toString());
                        int c = parseHex(cmdField.getText().toString(), 0xFF);
                        if (a < 0 || c < 0) {
                            toast("Código inválido");
                            return;
                        }
                        setCode(id, a, c);
                        sendNec(a, c);
                    }
                })
                .setNeutralButton("Cancelar", null);
        if (code >= 0) {
            b.setNegativeButton("Borrar", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int w) {
                    clearCode(id);
                }
            });
        }
        b.show();
    }

    private void manualTest() {
        pauseScan();
        final EditText addrField = hexField(addrText(lastAddr >= 0 ? lastAddr : scanAddr()), "Dirección (2 o 4 dígitos hex)");
        final EditText cmdField = hexField("", "Comando (2 dígitos hex)");
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(px(20), px(8), px(20), 0);
        box.addView(addrField);
        box.addView(cmdField);
        new AlertDialog.Builder(this)
                .setTitle("Probar un código")
                .setView(box)
                .setPositiveButton("Enviar", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        int a = parseAddr(addrField.getText().toString());
                        int c = parseHex(cmdField.getText().toString(), 0xFF);
                        if (a < 0 || c < 0) {
                            toast("Código inválido");
                            return;
                        }
                        sendNec(a, c);
                        lastAddr = a;
                        lastCmd = c;
                        updateScanUi();
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void copyCodes() {
        StringBuilder sb = new StringBuilder("Receptor 5.1 - códigos NEC\n");
        int n = 0;
        for (String[] b : BUTTONS) {
            int code = getCode(b[0]);
            if (code < 0) continue;
            n++;
            sb.append(b[1]).append(": dir=").append(fmtAddr(code >> 8))
                    .append(" cmd=").append(hex2(code & 0xFF)).append('\n');
        }
        if (n == 0) {
            toast("Todavía no hay códigos asignados");
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            cm.setPrimaryClip(ClipData.newPlainText("Códigos receptor", sb.toString()));
            toast(n + " códigos copiados al portapapeles");
        }
    }

    // ===================== Infrarrojo NEC =====================

    /** Trama NEC: 9000/4500, 32 bits LSB primero (dir baja, dir alta, cmd, ~cmd), bit de parada. */
    private static int[] necPattern(int addr, int cmd) {
        int[] bytes = {addr & 0xFF, (addr >> 8) & 0xFF, cmd & 0xFF, (~cmd) & 0xFF};
        int[] p = new int[2 + 64 + 2];
        int i = 0;
        p[i++] = 9000;
        p[i++] = 4500;
        for (int by : bytes) {
            for (int bit = 0; bit < 8; bit++) {
                p[i++] = 562;
                p[i++] = ((by >> bit) & 1) == 1 ? 1687 : 562;
            }
        }
        p[i++] = 562;
        p[i] = 30000;
        return p;
    }

    /** Código de repetición NEC (se envía mientras se mantiene presionado). */
    private static final int[] NEC_REPEAT = {9000, 2250, 562, 40000};

    private void sendNec(int addr, int cmd) {
        transmit(necPattern(addr, cmd));
    }

    private void transmit(int[] pattern) {
        if (ir == null || !ir.hasIrEmitter()) {
            toast("Sin emisor infrarrojo");
            return;
        }
        try {
            ir.transmit(FREQ, pattern);
        } catch (Exception e) {
            toast("Error al enviar: " + e.getMessage());
        }
    }

    // ===================== Utilidades =====================

    private static int[] buildAddrOrder() {
        int[] common = {0x00, 0x80, 0x01, 0x40, 0x02, 0x20, 0x04, 0x10, 0x08,
                0x7F, 0xFE, 0xFF, 0xBF, 0xFD, 0xDF, 0xFB, 0xEF, 0xF7, 0x03, 0xC0, 0x06, 0x60};
        int[] out = new int[256];
        boolean[] used = new boolean[256];
        int n = 0;
        for (int a : common) {
            if (!used[a]) {
                used[a] = true;
                out[n++] = a;
            }
        }
        for (int a = 0; a < 256; a++) {
            if (!used[a]) out[n++] = a;
        }
        return out;
    }

    private static int stdAddr(int a) {
        return (a & 0xFF) | (((~a) & 0xFF) << 8);
    }

    private static boolean isStd(int addr16) {
        return ((addr16 >> 8) & 0xFF) == ((~addr16) & 0xFF);
    }

    private static String fmtAddr(int addr16) {
        return isStd(addr16)
                ? String.format(Locale.ROOT, "0x%02X", addr16 & 0xFF)
                : String.format(Locale.ROOT, "0x%04X ext", addr16 & 0xFFFF);
    }

    private static String addrText(int addr16) {
        return isStd(addr16)
                ? String.format(Locale.ROOT, "%02X", addr16 & 0xFF)
                : String.format(Locale.ROOT, "%04X", addr16 & 0xFFFF);
    }

    private static String hex2(int v) {
        return String.format(Locale.ROOT, "0x%02X", v & 0xFF);
    }

    /** 2 dígitos = dirección estándar; 3 o 4 dígitos = dirección extendida de 16 bits. */
    private static int parseAddr(String s) {
        String t = cleanHex(s);
        if (t.isEmpty() || t.length() > 4) return -1;
        int v = parseHex(t, 0xFFFF);
        if (v < 0) return -1;
        return t.length() <= 2 ? stdAddr(v) : v;
    }

    private static int parseHex(String s, int max) {
        String t = cleanHex(s);
        if (t.isEmpty()) return -1;
        try {
            int v = Integer.parseInt(t, 16);
            return (v < 0 || v > max) ? -1 : v;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String cleanHex(String s) {
        String t = s.trim().toUpperCase(Locale.ROOT);
        if (t.startsWith("0X")) t = t.substring(2);
        return t;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    // ===================== UI =====================

    private View key(final String id) {
        final TextView b = new TextView(this);
        b.setText(labels.get(id));
        b.setTextSize(13);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        int color = "power".equals(id) ? RED : ("bt".equals(id) ? BLUE : KEY);
        keyColors.put(id, color);
        final GradientDrawable bg = rounded(color);
        b.setBackground(bg);
        keyViews.put(id, b);
        boolean rep = false;
        for (String[] x : BUTTONS) if (x[0].equals(id)) rep = "1".equals(x[2]);
        final boolean repeat = rep;

        final Runnable repeater = new Runnable() {
            @Override
            public void run() {
                transmit(NEC_REPEAT);
                handler.postDelayed(this, 110);
            }
        };

        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        if (editMode) {
                            editKey(id);
                            return true;
                        }
                        int code = getCode(id);
                        if (code < 0) {
                            toast("Sin código. Búscalo con el escáner o activa el modo edición.");
                            return true;
                        }
                        bg.setColor(Color.parseColor("#4A5060"));
                        sendNec(code >> 8, code & 0xFF);
                        if (repeat) handler.postDelayed(repeater, 450);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        handler.removeCallbacks(repeater);
                        refreshKeys();
                        return true;
                }
                return true;
            }
        });
        return b;
    }

    private EditText hexField(String value, String hint) {
        EditText f = new EditText(this);
        f.setHint(hint);
        f.setText(value);
        f.setSingleLine(true);
        f.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        return f;
    }

    private void confirm(String msg, final Runnable yes) {
        new AlertDialog.Builder(this)
                .setMessage(msg)
                .setPositiveButton("Sí", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int w) {
                        yes.run();
                    }
                })
                .setNegativeButton("No", null)
                .show();
    }

    private TextView note(String text, String color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Color.parseColor(color));
        t.setTextSize(13);
        t.setPadding(px(6), px(4), px(6), px(6));
        return t;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(14));
        return bg;
    }

    private TextView action(String label, int color, final Runnable onClick) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setBackground(rounded(color));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                onClick.run();
            }
        });
        return b;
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
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(54), 1f);
            int m = px(4);
            lp.setMargins(m, m, m, m);
            r.addView(v, lp);
        }
        return r;
    }

    private void toast(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(ReceptorActivity.this, s, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private int px(int value) {
        return Math.round(value * dp);
    }
}
