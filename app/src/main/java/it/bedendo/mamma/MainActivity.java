package it.bedendo.mamma;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Home screen with a few large numbered buttons, made for an elderly person
 * who is hard of hearing. A long press on the greeting opens the settings.
 */
public class MainActivity extends Activity {

    // "Space" look: dark sky, bright text, one neon colour per button.
    private static final int BG = Color.parseColor("#070B1E");
    private static final int BG_LOW = Color.parseColor("#1B1147");
    private static final int CARD = Color.parseColor("#141C3F");
    private static final int INK = Color.parseColor("#F4F7FF");
    private static final int MUTED = Color.parseColor("#BCC8E6");
    private static final int ACCENT = Color.parseColor("#5EE6FF");
    private static final int GREEN_BG = Color.parseColor("#0C2E24");
    private static final int GREEN = Color.parseColor("#7CF2B0");
    private static final int AMBER_BG = Color.parseColor("#3A2606");
    private static final int AMBER = Color.parseColor("#FFC561");
    private static final int GREY_BG = Color.parseColor("#1A2244");
    private static final int[] NEON = {
            Color.parseColor("#5EE6FF"), Color.parseColor("#C9A2FF"),
            Color.parseColor("#7CF2B0"), Color.parseColor("#FFC561")};

    private static final String AMPLIFIER_PACKAGE = "com.google.android.accessibility.soundamplifier";
    private static final String WHATSAPP_PACKAGE = "com.whatsapp";
    private static final int LOW_BATTERY = 20;
    private static final int REQUEST_PERMISSIONS = 1;
    private static final int REQUEST_CALL = 2;

    private static final String HOME = "home";
    private static final String LISTEN = "ascolto";
    private static final String PHONE = "telefono";
    private static final String CONFIG = "config";

    private SharedPreferences prefs;
    private LinearLayout root;
    private String screen = HOME;
    private int phoneLevel = -1;
    private boolean phoneCharging = false;
    private String pendingNumber = null;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final BroadcastReceiver batteryReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            readBattery(intent);
            if (HOME.equals(screen)) {
                render();
            }
        }
    };

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (HOME.equals(screen)) {
                render();
            }
            handler.postDelayed(this, 60000);
        }
    };

    private static class Item {
        final String label;
        final String hint;
        final Runnable action;

        Item(String label, String hint, Runnable action) {
            this.label = label;
            this.hint = hint;
            this.action = action;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("mamma", MODE_PRIVATE);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG_LOW);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackground(new SkyDrawable(getResources().getDisplayMetrics().density));
        scroll.setFillViewport(true);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(20));
        scroll.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(scroll);

        askPermissionsOnce();
        render();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Intent sticky = registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (sticky != null) {
            readBattery(sticky);
        }
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 60000);
        render();
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        try {
            unregisterReceiver(batteryReceiver);
        } catch (IllegalArgumentException ignored) {
            // Receiver was not registered.
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        // The Home button was pressed: go back to the first screen.
        if (!CONFIG.equals(screen)) {
            show(HOME);
        }
    }

    @Override
    public void onBackPressed() {
        show(HOME);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_CALL && pendingNumber != null) {
            String number = pendingNumber;
            pendingNumber = null;
            placeCall(number);
        } else {
            render();
        }
    }

    // ---------------------------------------------------------------- screens

    private void show(String next) {
        screen = next;
        render();
    }

    private void render() {
        root.removeAllViews();
        if (CONFIG.equals(screen)) {
            renderConfig();
            return;
        }

        String title;
        String sub;
        List<Item> items = new ArrayList<>();

        if (LISTEN.equals(screen)) {
            title = "Sentire meglio";
            sub = "Volume: " + volume() + " di " + maxVolume();
            items.add(new Item("Accendi", "Apre l'amplificatore", this::openAmplifier));
            items.add(new Item("Più forte", "Alza il volume", () -> changeVolume(AudioManager.ADJUST_RAISE)));
            items.add(new Item("Più piano", "Abbassa il volume", () -> changeVolume(AudioManager.ADJUST_LOWER)));
        } else if (PHONE.equals(screen)) {
            title = "Chi vuoi chiamare?";
            sub = "Tocca un numero.";
            for (int i = 1; i <= 3; i++) {
                final String name = prefs.getString("c" + i + "name", i == 1 ? "Massimo" : "").trim();
                final String number = prefs.getString("c" + i + "number", "").trim();
                if (!name.isEmpty()) {
                    items.add(new Item(name, number.isEmpty() ? "Numero da impostare" : number,
                            () -> call(number)));
                }
            }
            items.add(new Item("Emergenza", "Chiama il 112", this::dialEmergency));
        } else {
            title = greeting();
            sub = "Cosa vuoi fare? Tocca un numero.";
            items.add(new Item("Sentire meglio", "Accende l'amplificatore", () -> show(LISTEN)));
            items.add(new Item("Telefonare", "Chiama una persona", () -> show(PHONE)));
            items.add(new Item("WhatsApp", "Messaggi e videochiamate", this::openWhatsApp));
            items.add(new Item("Internet", "Cerca e leggi", this::openInternet));
        }

        TextView titleView = text(title, 36, true, INK);
        if (HOME.equals(screen)) {
            titleView.setOnLongClickListener(v -> {
                show(CONFIG);
                return true;
            });
        }
        root.addView(titleView);
        root.addView(text(sub, 21, false, MUTED), topMargin(4));

        if (HOME.equals(screen)) {
            root.addView(batteryRow(), topMargin(16));
        }

        for (int i = 0; i < items.size(); i++) {
            root.addView(bigButton(String.valueOf(i + 1), items.get(i)), topMargin(i == 0 ? 18 : 14));
        }

        if (!HOME.equals(screen)) {
            root.addView(homeButton(), topMargin(22));
        }
    }

    private String greeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        String hello = hour < 5 ? "Buonanotte" : hour < 13 ? "Buongiorno" : hour < 18 ? "Buon pomeriggio" : "Buonasera";
        String name = prefs.getString("name", "").trim();
        return name.isEmpty() ? hello + "!" : hello + ", " + name + "!";
    }

    // ---------------------------------------------------------------- actions

    private void openAmplifier() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(AMPLIFIER_PACKAGE);
        if (launch != null && start(launch)) {
            return;
        }
        toast("Amplificatore non trovato su questo telefono");
        Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + AMPLIFIER_PACKAGE));
        if (!start(store)) {
            start(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
    }

    private void openWhatsApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(WHATSAPP_PACKAGE);
        if (launch == null || !start(launch)) {
            toast("WhatsApp non è installato");
        }
    }

    private void openInternet() {
        if (!start(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.it")))) {
            toast("Nessun programma per Internet");
        }
    }

    private void call(String number) {
        if (number == null || number.isEmpty()) {
            toast("Numero non impostato");
            return;
        }
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            placeCall(number);
        } else {
            pendingNumber = number;
            requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, REQUEST_CALL);
        }
    }

    private void placeCall(String number) {
        Uri uri = Uri.parse("tel:" + Uri.encode(number));
        boolean direct = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        if (direct && start(new Intent(Intent.ACTION_CALL, uri))) {
            return;
        }
        if (!start(new Intent(Intent.ACTION_DIAL, uri))) {
            toast("Impossibile telefonare da questo dispositivo");
        }
    }

    private void dialEmergency() {
        // Android does not let apps place emergency calls directly:
        // the dialer opens with 112 already typed.
        if (!start(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))) {
            toast("Impossibile telefonare da questo dispositivo");
        }
    }

    private boolean start(Intent intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    // ----------------------------------------------------------------- volume

    private AudioManager audio() {
        return (AudioManager) getSystemService(Context.AUDIO_SERVICE);
    }

    private int volume() {
        return audio().getStreamVolume(AudioManager.STREAM_MUSIC);
    }

    private int maxVolume() {
        return audio().getStreamMaxVolume(AudioManager.STREAM_MUSIC);
    }

    private void changeVolume(int direction) {
        try {
            audio().adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI);
        } catch (SecurityException ignored) {
            // "Do not disturb" can block volume changes.
        }
        render();
    }

    // ---------------------------------------------------------------- battery

    private void readBattery(Intent intent) {
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        phoneLevel = (level >= 0 && scale > 0) ? Math.round(level * 100f / scale) : -1;
        phoneCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    /** Battery level of the connected Bluetooth earphones, or -1 when unknown. */
    private int earphonesLevel() {
        try {
            if (Build.VERSION.SDK_INT >= 31
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                return -1;
            }
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) {
                return -1;
            }
            Set<BluetoothDevice> devices = adapter.getBondedDevices();
            if (devices == null) {
                return -1;
            }
            Method method = BluetoothDevice.class.getMethod("getBatteryLevel");
            for (BluetoothDevice device : devices) {
                Object value = method.invoke(device);
                if (value instanceof Integer && (Integer) value >= 0) {
                    return (Integer) value;
                }
            }
        } catch (Exception ignored) {
            // Not every phone or earphone model reports the level.
        }
        return -1;
    }

    private View batteryRow() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);

        String phoneText;
        boolean phoneLow = phoneLevel >= 0 && phoneLevel <= LOW_BATTERY && !phoneCharging;
        if (phoneLevel < 0) {
            phoneText = "…";
        } else if (phoneCharging) {
            phoneText = "In carica " + phoneLevel + "%";
        } else if (phoneLow) {
            phoneText = "Da ricaricare";
        } else {
            phoneText = phoneLevel + "% carico";
        }
        View phone = tile("Telefono", phoneText, phoneLow ? AMBER_BG : GREEN_BG, phoneLow ? AMBER : GREEN);

        int ear = earphonesLevel();
        View earphones;
        if (ear < 0) {
            earphones = tile("Auricolari", "Non collegati", GREY_BG, MUTED);
        } else if (ear <= LOW_BATTERY) {
            earphones = tile("Auricolari", "Da ricaricare", AMBER_BG, AMBER);
        } else {
            earphones = tile("Auricolari", ear + "% carichi", GREEN_BG, GREEN);
        }

        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        left.rightMargin = dp(6);
        LinearLayout.LayoutParams right = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        right.leftMargin = dp(6);
        row.addView(phone, left);
        row.addView(earphones, right);
        return row;
    }

    private View tile(String label, String value, int background, int ink) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(10), dp(14), dp(10));
        box.setBackground(shape(background, dp(14), dp(2), ink));
        box.addView(text(label, 16, false, ink));
        box.addView(text(value, 21, true, ink));
        return box;
    }

    // ----------------------------------------------------------------- config

    private void renderConfig() {
        root.addView(text("Impostazioni", 30, true, INK));
        root.addView(text("Per chi prepara il telefono.", 17, false, MUTED), topMargin(4));

        final EditText name = field("Nome da mostrare nel saluto", prefs.getString("name", ""), false);
        final EditText[] names = new EditText[3];
        final EditText[] numbers = new EditText[3];
        for (int i = 0; i < 3; i++) {
            names[i] = field("Persona " + (i + 1) + ": nome",
                    prefs.getString("c" + (i + 1) + "name", i == 0 ? "Massimo" : ""), false);
            numbers[i] = field("Persona " + (i + 1) + ": numero di telefono",
                    prefs.getString("c" + (i + 1) + "number", ""), true);
        }

        root.addView(smallButton("Salva", ACCENT, BG, () -> {
            SharedPreferences.Editor editor = prefs.edit();
            editor.putString("name", name.getText().toString().trim());
            for (int i = 0; i < 3; i++) {
                editor.putString("c" + (i + 1) + "name", names[i].getText().toString().trim());
                editor.putString("c" + (i + 1) + "number", numbers[i].getText().toString().trim());
            }
            editor.apply();
            toast("Salvato");
            show(HOME);
        }), topMargin(20));
        root.addView(smallButton("Scegli la schermata principale", CARD, INK,
                () -> start(new Intent(Settings.ACTION_HOME_SETTINGS))), topMargin(12));
        root.addView(smallButton("Impostazioni del telefono", CARD, INK,
                () -> start(new Intent(Settings.ACTION_SETTINGS))), topMargin(12));
        root.addView(smallButton("Annulla", CARD, INK, () -> show(HOME)), topMargin(12));
    }

    private EditText field(String label, String value, boolean phone) {
        root.addView(text(label, 16, false, MUTED), topMargin(14));
        EditText edit = new EditText(this);
        edit.setText(value);
        edit.setSingleLine(true);
        edit.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        edit.setTextColor(INK);
        edit.setInputType(phone ? InputType.TYPE_CLASS_PHONE
                : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        root.addView(edit, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return edit;
    }

    private void askPermissionsOnce() {
        if (prefs.getBoolean("asked", false)) {
            return;
        }
        prefs.edit().putBoolean("asked", true).apply();
        List<String> wanted = new ArrayList<>();
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            wanted.add(Manifest.permission.CALL_PHONE);
        }
        if (Build.VERSION.SDK_INT >= 31
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            wanted.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (!wanted.isEmpty()) {
            requestPermissions(wanted.toArray(new String[0]), REQUEST_PERMISSIONS);
        }
    }

    // ------------------------------------------------------------------ views

    private View bigButton(String number, final Item item) {
        LinearLayout button = new LinearLayout(this);
        button.setOrientation(LinearLayout.HORIZONTAL);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(dp(12), dp(12), dp(12), dp(12));
        button.setMinimumHeight(dp(104));
        int neon = NEON[(Integer.parseInt(number) - 1) % NEON.length];
        button.setBackground(pressable(shape(CARD, dp(24), dp(3), neon)));
        button.setElevation(dp(6));
        button.setClickable(true);
        button.setFocusable(true);
        button.setContentDescription(number + ", " + item.label);
        button.setOnClickListener(v -> item.action.run());

        TextView badge = text(number, 46, true, BG);
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        badge.setBackground(shape(neon, dp(39), 0, neon));
        button.addView(badge, new LinearLayout.LayoutParams(dp(78), dp(78)));

        LinearLayout labels = new LinearLayout(this);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.addView(text(item.label, 29, true, INK));
        labels.addView(text(item.hint, 18, false, MUTED));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.leftMargin = dp(16);
        button.addView(labels, params);
        return button;
    }

    private View homeButton() {
        LinearLayout button = new LinearLayout(this);
        button.setOrientation(LinearLayout.HORIZONTAL);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setPadding(dp(12), dp(10), dp(12), dp(10));
        button.setMinimumHeight(dp(76));
        button.setBackground(pressable(shape(BG_LOW, dp(24), dp(3), INK)));
        button.setClickable(true);
        button.setFocusable(true);
        button.setContentDescription("0, Torna all'inizio");
        button.setOnClickListener(v -> show(HOME));

        TextView badge = text("0", 34, true, BG);
        badge.setGravity(Gravity.CENTER);
        badge.setIncludeFontPadding(false);
        badge.setBackground(shape(INK, dp(28), 0, INK));
        button.addView(badge, new LinearLayout.LayoutParams(dp(56), dp(56)));

        TextView label = text("Torna all'inizio", 25, true, INK);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        params.leftMargin = dp(16);
        button.addView(label, params);
        return button;
    }

    private View smallButton(String label, int background, int ink, final Runnable action) {
        TextView button = text(label, 21, true, ink);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(14), dp(12), dp(14));
        button.setBackground(pressable(shape(background, dp(14), dp(2), ACCENT)));
        button.setClickable(true);
        button.setFocusable(true);
        button.setOnClickListener(v -> action.run());
        return button;
    }

    private TextView text(String value, int sp, boolean bold, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL);
        return view;
    }

    private GradientDrawable shape(int fill, int radius, int strokeWidth, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setCornerRadius(radius);
        if (strokeWidth > 0) {
            drawable.setStroke(strokeWidth, strokeColor);
        }
        return drawable;
    }

    /** Adds a visible flash when the button is touched. */
    private Drawable pressable(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(Color.parseColor("#66FFFFFF")), content, null);
    }

    /** Night sky: a dark gradient with a fixed scattering of stars. */
    private static class SkyDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float density;

        SkyDrawable(float density) {
            this.density = density;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom, BG, BG_LOW, Shader.TileMode.CLAMP));
            canvas.drawRect(b, paint);
            paint.setShader(null);
            Random random = new Random(7);
            for (int i = 0; i < 90; i++) {
                float x = b.left + random.nextFloat() * b.width();
                float y = b.top + random.nextFloat() * b.height();
                float radius = (0.6f + random.nextFloat() * 1.2f) * density;
                paint.setColor(Color.argb(60 + random.nextInt(120), 255, 255, 255));
                canvas.drawCircle(x, y, radius, paint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    private LinearLayout.LayoutParams topMargin(int marginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(marginDp);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
