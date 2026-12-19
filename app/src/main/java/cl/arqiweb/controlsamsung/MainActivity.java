package cl.arqiweb.controlsamsung;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.ConsumerIrManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.CompoundButton;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSession;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * Control remoto para TV Samsung.
 * Botones por infrarrojo (Samsung32, 38 kHz) y escritura de texto por WiFi
 * (API WebSocket de las Smart TV Samsung).
 */
public class MainActivity extends Activity {

    private static final int FREQ = 38000;
    private static final int REQ_VOICE = 1001;
    private static final String APP_NAME = "Control Samsung";

    // Códigos Samsung32 (MSB primero)
    private static final long POWER  = 0xE0E040BFL;
    private static final long SOURCE = 0xE0E0807FL;
    private static final long HOME   = 0xE0E09E61L;
    private static final long BACK   = 0xE0E01AE5L;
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
    private static final int CARD = Color.parseColor("#1B1E24");
    private static final int KEY = Color.parseColor("#2A2E36");
    private static final int KEY_DARK = Color.parseColor("#1E2128");
    private static final int RED = Color.parseColor("#C62828");
    private static final int BLUE = Color.parseColor("#1565C0");
    private static final int GREEN = Color.parseColor("#2E7D32");
    private static final int PURPLE = Color.parseColor("#6A1B9A");
    private static final int YT_RED = Color.parseColor("#FF0000");

    // Teclado en pantalla de YouTube (cuadrícula). Fila 4 = barra espaciadora (col 0).
    // A B C D E F G | H I J K L M N | Ñ O P Q R S T | U V W X Y Z -
    private static final String[] YT_ROWS = {"abcdefg", "hijklmn", "ñopqrst", "uvwxyz-"};
    private static final int YT_SPACE_ROW = 4;
    private static final long YT_MOVE_MS = 200;
    private static final long YT_PRESS_MS = 320;

    private ConsumerIrManager ir;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private float dp;
    private SharedPreferences prefs;

    // WiFi
    private OkHttpClient client;
    private WebSocket ws;
    private boolean connected = false;
    private boolean triedFallback = false;
    private boolean firstTextSent = false;
    private volatile boolean certMismatch = false;
    private EditText ipField;
    private TextView status;

    // Texto
    private LinearLayout textPanel;
    private EditText textField;
    private boolean suppressWatcher = false;

    // Modo YouTube (escritura por infrarrojo recorriendo el teclado en pantalla)
    private boolean ytMode = false;
    private volatile boolean ytBusy = false;
    private TextView ytStatus;
    private final Runnable sendTextRunnable = new Runnable() {
        @Override
        public void run() {
            if (!ytMode) sendText(textField.getText().toString());
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dp = getResources().getDisplayMetrics().density;
        prefs = getSharedPreferences("tv", MODE_PRIVATE);
        ir = (ConsumerIrManager) getSystemService(CONSUMER_IR_SERVICE);
        client = buildClient();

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

        root.addView(row(action("🔊 Receptor 5.1", BLUE, new Runnable() {
            @Override
            public void run() {
                startActivity(new Intent(MainActivity.this, ReceptorActivity.class));
            }
        })));

        if (ir == null || !ir.hasIrEmitter()) {
            TextView warn = new TextView(this);
            warn.setText("No se detectó emisor infrarrojo en este celular.");
            warn.setTextColor(Color.parseColor("#FF8A80"));
            warn.setGravity(Gravity.CENTER);
            warn.setPadding(0, 0, 0, px(12));
            root.addView(warn);
        }

        // ---- Conexión WiFi ----
        LinearLayout wifiRow = new LinearLayout(this);
        wifiRow.setOrientation(LinearLayout.HORIZONTAL);
        wifiRow.setGravity(Gravity.CENTER_VERTICAL);
        ipField = new EditText(this);
        ipField.setHint("IP de la tele (ej: 192.168.1.50)");
        ipField.setHintTextColor(Color.parseColor("#7A808C"));
        ipField.setTextColor(Color.WHITE);
        ipField.setSingleLine(true);
        ipField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        ipField.setText(prefs.getString("ip", ""));
        ipField.setBackground(rounded(CARD));
        ipField.setPadding(px(12), px(10), px(12), px(10));
        LinearLayout.LayoutParams ipLp = new LinearLayout.LayoutParams(0, px(52), 1f);
        ipLp.setMargins(px(5), px(5), px(5), px(5));
        wifiRow.addView(ipField, ipLp);
        View connectBtn = action("Conectar", GREEN, new Runnable() {
            @Override
            public void run() {
                hideKeyboard(ipField);
                String ip = ipField.getText().toString().trim();
                if (ip.isEmpty()) {
                    toast("Escribe la IP de la tele");
                    return;
                }
                prefs.edit().putString("ip", ip).apply();
                connect(ip);
            }
        });
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(px(110), px(52));
        cLp.setMargins(px(5), px(5), px(5), px(5));
        wifiRow.addView(connectBtn, cLp);
        root.addView(wifiRow);

        status = new TextView(this);
        status.setTextColor(Color.parseColor("#9AA0AC"));
        status.setTextSize(13);
        status.setPadding(px(6), 0, px(6), px(6));
        status.setText("WiFi: sin conectar (solo para escribir texto)");
        root.addView(status);
        TextView forget = new TextView(this);
        forget.setText("Olvidar tele");
        forget.setTextColor(Color.parseColor("#7A808C"));
        forget.setTextSize(12);
        forget.setPadding(px(6), 0, px(6), px(8));
        forget.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                disconnect();
                String ip = prefs.getString("ip", "");
                prefs.edit().remove("token").remove("pin_" + ip).remove("ip").apply();
                ipField.setText("");
                setStatus("WiFi: datos de la tele borrados");
            }
        });
        root.addView(forget);

        // ---- Modo YouTube ----
        Switch ytSwitch = new Switch(this);
        ytSwitch.setText("Modo YouTube (escribe por infrarrojo)");
        ytSwitch.setTextColor(Color.WHITE);
        ytSwitch.setTextSize(15);
        ytSwitch.setPadding(px(8), px(8), px(8), px(8));
        ytMode = prefs.getBoolean("yt", false);
        ytSwitch.setChecked(ytMode);
        ytSwitch.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                ytMode = checked;
                prefs.edit().putBoolean("yt", checked).apply();
                applyYtStyle();
                if (checked) openTextPanel(false);
            }
        });
        root.addView(ytSwitch);

        // ---- Voz y teclado ----
        root.addView(row(
                action("🎤 Dictar", PURPLE, new Runnable() {
                    @Override
                    public void run() {
                        startVoice();
                    }
                }),
                action("⌨ Teclado", PURPLE, new Runnable() {
                    @Override
                    public void run() {
                        openTextPanel(true);
                    }
                })));

        textPanel = new LinearLayout(this);
        textPanel.setOrientation(LinearLayout.VERTICAL);
        textPanel.setVisibility(View.GONE);
        textField = new EditText(this);
        textField.setHint("Lo que escribas aparece en la tele");
        textField.setHintTextColor(Color.parseColor("#7A808C"));
        textField.setTextColor(Color.WHITE);
        textField.setSingleLine(true);
        textField.setImeOptions(EditorInfo.IME_ACTION_DONE);
        textField.setBackground(rounded(CARD));
        textField.setPadding(px(12), px(10), px(12), px(10));
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, px(52));
        tLp.setMargins(px(5), px(5), px(5), px(5));
        textPanel.addView(textField, tLp);
        ytStatus = new TextView(this);
        ytStatus.setTextColor(Color.parseColor("#FFCDD2"));
        ytStatus.setTextSize(13);
        ytStatus.setPadding(px(8), 0, px(8), 0);
        ytStatus.setVisibility(View.GONE);
        textPanel.addView(ytStatus);
        textField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override
            public void afterTextChanged(Editable s) {
                if (suppressWatcher) return;
                handler.removeCallbacks(sendTextRunnable);
                handler.postDelayed(sendTextRunnable, 350);
            }
        });
        textField.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                finishText();
                return true;
            }
        });
        textPanel.addView(row(
                action("Borrar", KEY, new Runnable() {
                    @Override
                    public void run() {
                        if (ytBusy) {
                            ytBusy = false;
                            setYtStatus("Escritura detenida");
                        }
                        suppressWatcher = true;
                        textField.setText("");
                        suppressWatcher = false;
                    }
                }),
                action("✓ Listo", GREEN, new Runnable() {
                    @Override
                    public void run() {
                        finishText();
                    }
                })));
        root.addView(textPanel);
        applyYtStyle();

        // ---- Control infrarrojo ----
        root.addView(gap(10));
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

    @Override
    protected void onStart() {
        super.onStart();
        String ip = prefs.getString("ip", "");
        if (!ip.isEmpty() && ws == null) connect(ip);
    }

    @Override
    protected void onStop() {
        super.onStop();
        handler.removeCallbacksAndMessages(null);
        ytBusy = false;
        disconnect();
    }

    // ===================== WiFi (WebSocket Samsung) =====================

    /**
     * Cliente solo para hablar con la tele en la red local.
     * La tele usa un certificado propio (autofirmado), así que se fija la huella
     * del certificado la primera vez (TOFU) y luego se rechaza cualquier otro.
     */
    private OkHttpClient buildClient() {
        OkHttpClient.Builder b = new OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(0, TimeUnit.MILLISECONDS)
                .pingInterval(20, TimeUnit.SECONDS)
                .followRedirects(false)
                .followSslRedirects(false);
        try {
            final X509TrustManager pinned = new X509TrustManager() {
                @Override
                public void checkClientTrusted(X509Certificate[] c, String a) throws CertificateException {
                    throw new CertificateException("No soportado");
                }

                @Override
                public void checkServerTrusted(X509Certificate[] chain, String a) throws CertificateException {
                    if (chain == null || chain.length == 0) throw new CertificateException("Sin certificado");
                    String fp = sha256(chain[0].getEncoded());
                    String ip = prefs.getString("ip", "");
                    String saved = prefs.getString("pin_" + ip, "");
                    if (saved.isEmpty()) {
                        prefs.edit().putString("pin_" + ip, fp).apply();
                    } else if (!saved.equals(fp)) {
                        certMismatch = true;
                        throw new CertificateException("El certificado de la tele cambió");
                    }
                }

                @Override
                public X509Certificate[] getAcceptedIssuers() {
                    return new X509Certificate[0];
                }
            };
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, new TrustManager[]{pinned}, new SecureRandom());
            b.sslSocketFactory(ctx.getSocketFactory(), pinned);
            b.hostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(String hostname, SSLSession session) {
                    // Solo se acepta la IP local que el usuario configuró.
                    return hostname.equals(prefs.getString("ip", "")) && isPrivateIp(hostname);
                }
            });
        } catch (Exception ignored) { }
        return b.build();
    }

    private static String sha256(byte[] data) throws CertificateException {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new CertificateException(e);
        }
    }

    /** Acepta solo IPv4 de redes privadas (casa): 10.x, 172.16-31.x, 192.168.x. */
    private static boolean isPrivateIp(String ip) {
        String[] parts = ip.split("\\.");
        if (parts.length != 4) return false;
        int[] n = new int[4];
        try {
            for (int i = 0; i < 4; i++) {
                if (parts[i].isEmpty() || parts[i].length() > 3) return false;
                n[i] = Integer.parseInt(parts[i]);
                if (n[i] < 0 || n[i] > 255) return false;
            }
        } catch (NumberFormatException e) {
            return false;
        }
        return n[0] == 10
                || (n[0] == 172 && n[1] >= 16 && n[1] <= 31)
                || (n[0] == 192 && n[1] == 168);
    }

    private void connect(String ip) {
        disconnect();
        if (!isPrivateIp(ip)) {
            setStatus("WiFi: esa IP no es de tu red local. Usa la IP que muestra la tele (ej: 192.168.1.50).");
            return;
        }
        triedFallback = false;
        certMismatch = false;
        openSocket(ip, true);
    }

    private void openSocket(final String ip, final boolean secure) {
        String name = Base64.encodeToString(APP_NAME.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
        String token = prefs.getString("token", "");
        String url = (secure ? "wss://" + ip + ":8002" : "ws://" + ip + ":8001")
                + "/api/v2/channels/samsung.remote.control?name=" + name;
        if (secure && !token.isEmpty()) url += "&token=" + token;

        setStatus("WiFi: conectando… (si la tele pregunta, elige Permitir)");
        Request req = new Request.Builder().url(url).build();
        ws = client.newWebSocket(req, new WebSocketListener() {
            @Override
            public void onMessage(WebSocket webSocket, String text) {
                handleMessage(text);
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                connected = false;
                if (webSocket != ws) return;
                if (certMismatch) {
                    setStatus("WiFi: bloqueado por seguridad: el certificado de la tele cambió. Si cambiaste o reseteaste la tele, toca \"Olvidar tele\".");
                    return;
                }
                // Si la tele ya se conectó cifrada antes, no se permite bajar a la conexión sin cifrar.
                boolean knownSecure = !prefs.getString("pin_" + ip, "").isEmpty();
                if (secure && !triedFallback && !knownSecure) {
                    triedFallback = true;
                    openSocket(ip, false);
                } else {
                    setStatus("WiFi: no se pudo conectar. Revisa la IP y que la tele esté encendida en la misma red.");
                }
            }

            @Override
            public void onClosed(WebSocket webSocket, int code, String reason) {
                connected = false;
                if (webSocket == ws) setStatus("WiFi: desconectado");
            }
        });
    }

    private void handleMessage(String text) {
        try {
            JSONObject o = new JSONObject(text);
            String event = o.optString("event");
            if ("ms.channel.connect".equals(event)) {
                connected = true;
                firstTextSent = false;
                JSONObject data = o.optJSONObject("data");
                if (data != null) {
                    String token = data.optString("token", "");
                    if (!token.isEmpty()) prefs.edit().putString("token", token).apply();
                }
                setStatus("WiFi: conectado ✓ — ya puedes dictar o escribir");
            } else if ("ms.channel.unauthorized".equals(event)) {
                connected = false;
                setStatus("WiFi: la tele rechazó la conexión. Permítela en Configuración → General → Administrador de dispositivos externos.");
            } else if ("ms.remote.imeStart".equals(event)) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        openTextPanel(false);
                    }
                });
            }
        } catch (Exception ignored) { }
    }

    private void disconnect() {
        if (ws != null) {
            WebSocket old = ws;
            ws = null;
            old.close(1000, null);
        }
        connected = false;
    }

    private boolean checkConnected() {
        if (connected && ws != null) return true;
        toast("Conecta la tele por WiFi primero (arriba)");
        return false;
    }

    private void sendText(String text) {
        if (text.isEmpty() || !checkConnected()) return;
        try {
            if (!firstTextSent) {
                JSONObject p = new JSONObject();
                p.put("event", "custom.remote.textReceived");
                p.put("to", "broadcast");
                JSONObject m = new JSONObject();
                m.put("method", "ms.channel.emit");
                m.put("params", p);
                ws.send(m.toString());
                firstTextSent = true;
            }
            JSONObject p = new JSONObject();
            p.put("Cmd", Base64.encodeToString(text.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
            p.put("DataOfCmd", "base64");
            p.put("TypeOfRemote", "SendInputString");
            JSONObject m = new JSONObject();
            m.put("method", "ms.remote.control");
            m.put("params", p);
            ws.send(m.toString());
        } catch (Exception e) {
            toast("Error al enviar texto");
        }
    }

    private void sendTextEnd() {
        if (!connected || ws == null) return;
        try {
            JSONObject p = new JSONObject();
            p.put("TypeOfRemote", "SendInputEnd");
            JSONObject m = new JSONObject();
            m.put("method", "ms.remote.control");
            m.put("params", p);
            ws.send(m.toString());
            firstTextSent = false;
        } catch (Exception ignored) { }
    }

    // ===================== Texto, voz y teclado =====================

    private void openTextPanel(boolean showKeyboard) {
        textPanel.setVisibility(View.VISIBLE);
        if (showKeyboard) {
            textField.requestFocus();
            textField.postDelayed(new Runnable() {
                @Override
                public void run() {
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(textField, InputMethodManager.SHOW_IMPLICIT);
                }
            }, 150);
        }
    }

    private void finishText() {
        handler.removeCallbacks(sendTextRunnable);
        String t = textField.getText().toString();
        if (ytMode) {
            hideKeyboard(textField);
            if (!t.isEmpty()) typeOnYouTube(t);
            return;
        }
        if (!t.isEmpty()) sendText(t);
        sendTextEnd();
        suppressWatcher = true;
        textField.setText("");
        suppressWatcher = false;
        hideKeyboard(textField);
        textPanel.setVisibility(View.GONE);
    }

    private void startVoice() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL");
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "Di lo que quieres escribir en la tele");
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (ActivityNotFoundException e) {
            toast("Este celular no tiene reconocimiento de voz (instala la app de Google)");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_VOICE || resultCode != RESULT_OK || data == null) return;
        ArrayList<String> res = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        if (res == null || res.isEmpty()) return;
        String spoken = res.get(0);
        openTextPanel(false);
        suppressWatcher = true;
        textField.setText(spoken);
        textField.setSelection(spoken.length());
        suppressWatcher = false;
        if (ytMode) typeOnYouTube(spoken);
        else sendText(spoken);
    }

    private void hideKeyboard(View v) {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(v.getWindowToken(), 0);
        v.clearFocus();
    }

    // ===================== Modo YouTube =====================

    private void applyYtStyle() {
        textField.setBackground(rounded(ytMode ? YT_RED : CARD));
        textField.setHint(ytMode
                ? "Texto para YouTube (pon el cursor en la \"a\")"
                : "Lo que escribas aparece en la tele");
        textField.setHintTextColor(ytMode ? Color.parseColor("#FFCDD2") : Color.parseColor("#7A808C"));
        ytStatus.setVisibility(ytMode ? View.VISIBLE : View.GONE);
        if (ytMode && !ytBusy) {
            ytStatus.setText("En YouTube deja el cursor sobre la letra \"a\" antes de escribir.");
        }
    }

    private void setYtStatus(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                ytStatus.setText(s);
            }
        });
    }

    private static String normalizeYt(String raw) {
        // La ñ se conserva (está en el teclado); el resto de los tildes se quitan.
        String t = raw.toLowerCase(Locale.ROOT).replace("ñ", "\u0001");
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return t.replace("\u0001", "ñ");
    }

    private static int[] findYt(char ch) {
        for (int r = 0; r < YT_ROWS.length; r++) {
            int c = YT_ROWS[r].indexOf(ch);
            if (c >= 0) return new int[]{r, c};
        }
        return null;
    }

    private static void moveYt(ArrayList<long[]> steps, int r, int c, int tr, int tc) {
        while (r < tr) { steps.add(new long[]{DOWN, YT_MOVE_MS}); r++; }
        while (r > tr) { steps.add(new long[]{UP, YT_MOVE_MS}); r--; }
        while (c < tc) { steps.add(new long[]{RIGHT, YT_MOVE_MS}); c++; }
        while (c > tc) { steps.add(new long[]{LEFT, YT_MOVE_MS}); c--; }
    }

    /** Escribe el texto recorriendo el teclado de YouTube con flechas + OK. Parte y termina en la "a". */
    private void typeOnYouTube(String raw) {
        if (ytBusy) {
            toast("Espera, todavía está escribiendo");
            return;
        }
        String t = normalizeYt(raw);
        final ArrayList<long[]> steps = new ArrayList<>();
        int r = 0, c = 0;
        int skipped = 0;
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            if (ch >= '0' && ch <= '9') {
                steps.add(new long[]{NUMS[ch - '0'], YT_PRESS_MS});
                continue;
            }
            if (ch == ' ') {
                moveYt(steps, r, c, YT_SPACE_ROW - 1, 0);
                steps.add(new long[]{DOWN, YT_MOVE_MS});
                steps.add(new long[]{OK, YT_PRESS_MS});
                steps.add(new long[]{UP, YT_MOVE_MS});
                r = YT_SPACE_ROW - 1;
                c = 0;
                continue;
            }
            int[] pos = findYt(ch);
            if (pos == null) {
                skipped++;
                continue;
            }
            moveYt(steps, r, c, pos[0], pos[1]);
            steps.add(new long[]{OK, YT_PRESS_MS});
            r = pos[0];
            c = pos[1];
        }
        moveYt(steps, r, c, 0, 0);
        if (steps.isEmpty()) return;
        if (skipped > 0) toast("Se omitieron " + skipped + " caracteres que no están en el teclado");

        ytBusy = true;
        final int total = steps.size();
        final int[] idx = {0};
        handler.post(new Runnable() {
            @Override
            public void run() {
                if (!ytBusy) return;
                if (idx[0] >= total) {
                    ytBusy = false;
                    setYtStatus("Listo ✓ (el cursor volvió a la \"a\")");
                    return;
                }
                long[] st = steps.get(idx[0]++);
                send(st[0]);
                setYtStatus("Escribiendo en YouTube… " + (idx[0] * 100 / total) + "%  (toca Borrar para detener)");
                handler.postDelayed(this, st[1]);
            }
        });
    }

    // ===================== Infrarrojo =====================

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
            toast("Sin emisor infrarrojo");
            return;
        }
        try {
            ir.transmit(FREQ, samsungPattern(code));
        } catch (Exception e) {
            toast("Error al enviar: " + e.getMessage());
        }
    }

    // ===================== UI =====================

    private GradientDrawable rounded(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(px(16));
        return bg;
    }

    private View action(String label, int color, final Runnable onClick) {
        TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(16);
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

    private View key(String label, final long code, final boolean repeat, int color) {
        final TextView b = new TextView(this);
        b.setText(label);
        b.setTextColor(Color.WHITE);
        b.setTextSize(17);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setGravity(Gravity.CENTER);
        b.setMinHeight(px(64));
        final GradientDrawable bg = rounded(color);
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
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(60), 1f);
            int m = px(5);
            lp.setMargins(m, m, m, m);
            r.addView(v, lp);
        }
        return r;
    }

    private void setStatus(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                status.setText(s);
            }
        });
    }

    private void toast(final String s) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(MainActivity.this, s, Toast.LENGTH_SHORT).show();
            }
        });
    }

    private int px(int value) {
        return Math.round(value * dp);
    }
}
