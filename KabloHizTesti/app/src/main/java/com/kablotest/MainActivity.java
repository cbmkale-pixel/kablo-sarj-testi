package com.kablotest;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Locale;

/** Kablo/Şarj Testi: şarj akımı (mA), voltaj ve güç (W) değerlerini ölçüp kabloları karşılaştırır. */
public class MainActivity extends Activity {
    static final long TICK = 500;       // ms
    static final int SAMPLES = 30;      // 30 x 0.5 sn = 15 sn ölçüm

    static class Result { String name; double avg, peak, watt; Result(String n, double a, double p, double w){name=n;avg=a;peak=p;watt=w;} }

    final ArrayList<Result> results = new ArrayList<>();
    final Handler h = new Handler(Looper.getMainLooper());

    TextView live, sub, info, verdict;
    EditText nameBox;
    Button btn;
    ChartView chart;

    boolean measuring = false;
    int n = 0;
    double sum = 0, peak = 0, sumV = 0;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(28), dp(18), dp(12));
        root.setBackgroundColor(Color.WHITE);

        root.addView(text("Kablo & Şarj Testi", 22, true));
        info = text("Şarj aletine takılı kabloyu telefona bağlayın, kablo adını yazıp \"15 sn Ölç\"e basın. "
                + "Adil karşılaştırma için hep aynı şarj aleti ve benzer pil seviyesi (%80'in altı) kullanın.", 13, false);
        info.setPadding(0, dp(6), 0, dp(8));
        root.addView(info);

        nameBox = new EditText(this);
        nameBox.setHint("Kablo adı");
        nameBox.setText("Kablo 1");
        root.addView(nameBox);

        btn = new Button(this);
        btn.setText("15 sn Ölç");
        btn.setOnClickListener(v -> startMeasure());
        root.addView(btn);

        live = text("— mA", 40, true);
        live.setGravity(Gravity.CENTER);
        live.setPadding(0, dp(10), 0, dp(2));
        root.addView(live);

        sub = text("", 13, false); sub.setGravity(Gravity.CENTER); root.addView(sub);
        verdict = text("", 15, true); verdict.setGravity(Gravity.CENTER); verdict.setPadding(0, dp(4), 0, dp(4));
        root.addView(verdict);

        chart = new ChartView(this);
        root.addView(chart, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
        h.post(tick);
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    TextView text(String s, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(Color.rgb(30, 30, 30));
        if (bold) t.setTypeface(null, android.graphics.Typeface.BOLD);
        return t;
    }

    /** Anlık şarj akımı mA. Cihazlara göre µA ya da mA döner; büyük değerler µA kabul edilir. */
    double currentMa() {
        BatteryManager bm = (BatteryManager) getSystemService(Context.BATTERY_SERVICE);
        double v = Math.abs((double) bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW));
        return v > 20000 ? v / 1000.0 : v;
    }

    void startMeasure() {
        if (measuring) return;
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int plugged = i == null ? 0 : i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        if (plugged == 0) { verdict.setText("Önce şarj kablosunu takın."); verdict.setTextColor(Color.rgb(180, 0, 0)); return; }
        measuring = true; n = 0; sum = 0; peak = 0; sumV = 0;
        btn.setEnabled(false);
        verdict.setText("Ölçülüyor…"); verdict.setTextColor(Color.DKGRAY);
    }

    final Runnable tick = new Runnable() {
        @Override public void run() {
            Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            double ma = currentMa();
            int mv = i == null ? 0 : i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0);
            int plugged = i == null ? 0 : i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
            int level = i == null ? -1 : i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int temp = i == null ? 0 : i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
            String src = plugged == 0 ? "takılı değil" : plugged == BatteryManager.BATTERY_PLUGGED_USB ? "USB (bilgisayar)"
                    : plugged == BatteryManager.BATTERY_PLUGGED_AC ? "şarj adaptörü" : "kablosuz/diğer";
            live.setText(plugged == 0 ? "— mA" : String.format(Locale.US, "%.0f mA", ma));
            sub.setText(String.format(Locale.US, "%s · pil %%%d · %.2f V · %.1f°C · ~%.1f W",
                    src, level, mv / 1000.0, temp / 10.0, ma * mv / 1e6));

            if (measuring) {
                n++; sum += ma; sumV += mv; if (ma > peak) peak = ma;
                btn.setText("Ölçülüyor " + n + "/" + SAMPLES);
                if (n >= SAMPLES) finish();
            }
            h.postDelayed(this, TICK);
        }
    };

    void finish() {
        measuring = false;
        btn.setEnabled(true); btn.setText("15 sn Ölç");
        double avg = sum / n, watt = avg * (sumV / n) / 1e6;
        String nm = nameBox.getText().toString().trim();
        if (nm.isEmpty()) nm = "Kablo " + (results.size() + 1);
        results.add(new Result(nm, avg, peak, watt));
        String lbl; int col;
        if (avg < 500) { lbl = "Çok zayıf: kablo veya adaptör sorunlu olabilir"; col = Color.rgb(190, 30, 30); }
        else if (avg < 1200) { lbl = "Normal / yavaş şarj"; col = Color.rgb(200, 120, 0); }
        else if (avg < 2500) { lbl = "İyi: hızlı şarj"; col = Color.rgb(40, 140, 60); }
        else { lbl = "Çok iyi: yüksek güç aktarıyor"; col = Color.rgb(0, 120, 60); }
        verdict.setText(String.format(Locale.US, "%s: ort. %.0f mA, tepe %.0f mA (~%.1f W)\n%s", nm, avg, peak, watt, lbl));
        verdict.setTextColor(col);
        if (nm.matches(".*\\s\\d+$")) {
            int k = nm.lastIndexOf(' ');
            nameBox.setText(nm.substring(0, k + 1) + (Integer.parseInt(nm.substring(k + 1)) + 1));
        }
        chart.invalidate();
    }

    class ChartView extends View {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        ChartView(Context c) { super(c); }
        @Override protected void onDraw(Canvas c) {
            int W = getWidth(), H = getHeight();
            p.setTextAlign(Paint.Align.CENTER);
            if (results.isEmpty()) {
                p.setColor(Color.GRAY); p.setTextSize(dp(14));
                c.drawText("Henüz sonuç yok", W / 2f, H / 2f, p); return;
            }
            double mx = 1, best = 0;
            for (Result r : results) { mx = Math.max(mx, r.avg); best = Math.max(best, r.avg); }
            mx *= 1.2;
            float slot = (W - dp(8)) / (float) results.size();
            float bw = Math.min(dp(60), slot * 0.6f);
            for (int i = 0; i < results.size(); i++) {
                Result r = results.get(i);
                float x = dp(4) + slot * i + slot / 2;
                float h = (float) ((H - dp(50)) * r.avg / mx);
                p.setColor(r.avg == best && results.size() > 1 ? Color.rgb(43, 182, 115) : Color.rgb(47, 125, 225));
                c.drawRect(x - bw / 2, H - dp(26) - h, x + bw / 2, H - dp(26), p);
                p.setColor(Color.BLACK); p.setTextSize(dp(12));
                c.drawText(String.format(Locale.US, "%.0f mA", r.avg), x, H - dp(30) - h, p);
                String nm = r.name.length() > 10 ? r.name.substring(0, 10) + "…" : r.name;
                c.drawText(nm, x, H - dp(8), p);
            }
        }
    }
}
