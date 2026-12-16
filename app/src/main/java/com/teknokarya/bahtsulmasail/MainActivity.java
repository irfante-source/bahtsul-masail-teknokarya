package com.teknokarya.bahtsulmasail;
import android.Manifest;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.sqlite.*;
import android.os.Bundle;
import android.print.*;
import android.speech.RecognizerIntent;
import android.webkit.*;
import android.widget.Toast;
import androidx.appcompat.app.AppCompatActivity;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.ArrayList;

public class MainActivity extends AppCompatActivity {
    private WebView webView;
    private DatabaseHelper dbHelper;
    private static final String OTA_BASE = "https://raw.githubusercontent.com/irfante-source/bahtsul-masail-teknokarya/main/";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        copyTuratsDb();
        prepareOtaDir();
        dbHelper = new DatabaseHelper(this);
        webView = new WebView(this);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowFileAccessFromFileURLs(true);
        s.setAllowUniversalAccessFromFileURLs(true);
        webView.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r){String u=r.getUrl().toString();if(u.startsWith("http")||u.startsWith("whatsapp:")){try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(u)));}catch(Exception e){Toast.makeText(MainActivity.this,"Aplikasi tujuan tidak ditemukan",Toast.LENGTH_SHORT).show();}return true;}return false;}});
        webView.setWebChromeClient(new WebChromeClient());
        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        setContentView(webView);
        File otaIdx = new File(getFilesDir(), "web_ota/index.html");
        webView.loadUrl(otaIdx.exists() && otaIdx.length() > 1000 ? "file://" + otaIdx.getAbsolutePath() : "file:///android_asset/index.html");
        checkOtaUpdate();
    }
    private void prepareOtaDir() {
        try {
            File otaDir = new File(getFilesDir(), "web_ota");
            File imgDir = new File(otaDir, "images");
            if (!imgDir.exists()) imgDir.mkdirs();
            File idx = new File(otaDir, "index.html");
            if (!idx.exists()) copyAsset("index.html", idx);
            String[] imgs = getAssets().list("images");
            if (imgs != null) for (String im : imgs) { File t = new File(imgDir, im); if (!t.exists()) copyAsset("images/" + im, t); }
        } catch (Exception ignored) {}
    }
    private void copyAsset(String src, File dst) {
        try (InputStream is = getAssets().open(src); OutputStream os = new FileOutputStream(dst)) {
            byte[] b = new byte[8192]; int l; while ((l = is.read(b)) > 0) os.write(b, 0, l);
        } catch (Exception ignored) {}
    }
    private void checkOtaUpdate() {
        new Thread(() -> {
            try {
                SharedPreferences sp = getSharedPreferences("mizanul_ota", MODE_PRIVATE);
                int cur = sp.getInt("ota_version", 1);
                String js = dlText(OTA_BASE + "ota/version.json?t=" + System.currentTimeMillis());
                if (js == null) return;
                JSONObject meta = new JSONObject(js);
                int rem = meta.optInt("version", 1);
                if (rem <= cur) return;
                JSONArray arr = meta.optJSONArray("files");
                if (arr == null) return;
                File otaDir = new File(getFilesDir(), "web_ota");
                for (int i = 0; i < arr.length(); i++) {
                    String rp = arr.getString(i);
                    File tmp = new File(otaDir, rp + ".tmp"); tmp.getParentFile().mkdirs();
                    if (!dlBin(OTA_BASE + "app/src/main/assets/" + rp + "?t=" + System.currentTimeMillis(), tmp) || tmp.length() == 0) { tmp.delete(); return; }
                    File fin = new File(otaDir, rp); if (fin.exists()) fin.delete(); tmp.renameTo(fin);
                }
                sp.edit().putInt("ota_version", rem).apply();
                runOnUiThread(() -> { Toast.makeText(this, "Pembaruan Mizanul Masail diterapkan", Toast.LENGTH_SHORT).show(); webView.reload(); });
            } catch (Exception ignored) {}
        }).start();
    }
    private String dlText(String u) {
        try { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(6000); c.setReadTimeout(8000); if (c.getResponseCode() != 200) return null; BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8")); StringBuilder s = new StringBuilder(); String l; while ((l = r.readLine()) != null) s.append(l); r.close(); return s.toString(); } catch (Exception e) { return null; }
    }
    private boolean dlBin(String u, File d) {
        try { HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection(); c.setConnectTimeout(8000); c.setReadTimeout(15000); if (c.getResponseCode() != 200) return false; try (InputStream i = c.getInputStream(); OutputStream o = new FileOutputStream(d)) { byte[] b = new byte[8192]; int l; while ((l = i.read(b)) > 0) o.write(b, 0, l); } return true; } catch (Exception e) { return false; }
    }
    private void copyTuratsDb() {
        File db = getDatabasePath("kitab_turats.db"); if (db.exists() && db.length() > 80000000L) return; db.getParentFile().mkdirs(); copyAsset("kitab_turats.db", db);
    }
    public class AndroidBridge {
        @JavascriptInterface public String getAppMode() { return BuildConfig.APP_MODE; }
        @JavascriptInterface public String cariKitabLokal(String kw, String mode) {
            JSONArray res = new JSONArray(); File dbFile = getDatabasePath("kitab_turats.db"); if (!dbFile.exists() || kw == null) return res.toString();
            String cl = kw.replaceAll("[^\\p{IsArabic}\\s]", " ").trim(); if (cl.isEmpty()) return res.toString();
            String fq = cl.replaceAll("\\s+", " OR "); SQLiteDatabase db = null;
            try { db = SQLiteDatabase.openDatabase(dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                if ("4_madzhab".equals(mode)) { for (String m : new String[]{"syafiiyah","hanafiyah","malikiyah","hanabilah"}) qKat(db, fq, m, 2, res); }
                else if ("syafiiyah".equals(mode)||"tafsir".equals(mode)||"hadis".equals(mode)||"nahwu".equals(mode)) qKat(db, fq, mode, 5, res);
                else qAll(db, fq, 5, res);
            } catch (Exception ignored) {} finally { if (db != null) db.close(); } return res.toString();
        }
        private void qKat(SQLiteDatabase db, String fq, String k, int lim, JSONArray out) {
            try (Cursor c = db.rawQuery("SELECT k.kitab,k.kategori,k.level_tarjih,k.halaman,k.teks_arab FROM kitab_isi k JOIN kitab_fts f ON k.id=f.rowid WHERE kitab_fts MATCH ? AND k.kategori=? ORDER BY k.level_tarjih ASC, bm25(kitab_fts) ASC LIMIT "+lim, new String[]{fq,k})) {
                while (c.moveToNext()) { JSONObject o = new JSONObject(); o.put("kitab", c.getString(0)+" ["+c.getString(1).toUpperCase()+"]"); o.put("level", c.getInt(2)); o.put("halaman", c.getInt(3)); o.put("teks_arab", c.getString(4)); out.put(o); }
            } catch (Exception ignored) {}
        }
        private void qAll(SQLiteDatabase db, String fq, int lim, JSONArray out) {
            try (Cursor c = db.rawQuery("SELECT k.kitab,k.kategori,k.level_tarjih,k.halaman,k.teks_arab FROM kitab_isi k JOIN kitab_fts f ON k.id=f.rowid WHERE kitab_fts MATCH ? ORDER BY k.level_tarjih ASC, bm25(kitab_fts) ASC LIMIT "+lim, new String[]{fq})) {
                while (c.moveToNext()) { JSONObject o = new JSONObject(); o.put("kitab", c.getString(0)+" ["+c.getString(1).toUpperCase()+"]"); o.put("level", c.getInt(2)); o.put("halaman", c.getInt(3)); o.put("teks_arab", c.getString(4)); out.put(o); }
            } catch (Exception ignored) {}
        }
        @JavascriptInterface public void startVoiceInput() {
            runOnUiThread(() -> { if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 101); else { Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH); i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID"); startActivityForResult(i, 102); } });
        }
        @JavascriptInterface public boolean simpanArsip(String p, String m, String j) {
            try { ContentValues v = new ContentValues(); v.put("pertanyaan", p); v.put("mode", m); v.put("jawaban", j); v.put("tanggal", System.currentTimeMillis()); return dbHelper.getWritableDatabase().insert("arsip", null, v) != -1; } catch (Exception e) { return false; }
        }
        @JavascriptInterface public String ambilSemuaArsip() {
            JSONArray a = new JSONArray(); try (Cursor c = dbHelper.getReadableDatabase().rawQuery("SELECT id,pertanyaan,mode,jawaban,tanggal FROM arsip ORDER BY id DESC", null)) { while (c.moveToNext()) { JSONObject o = new JSONObject(); o.put("id", c.getLong(0)); o.put("pertanyaan", c.getString(1)); o.put("mode", c.getString(2)); o.put("jawaban", c.getString(3)); o.put("tanggal", c.getLong(4)); a.put(o); } } catch (Exception ignored) {} return a.toString();
        }
        @JavascriptInterface public void bagikanApk(){runOnUiThread(()->{try{File d=new File(MainActivity.this.getCacheDir(),"apk_share");if(!d.exists())d.mkdirs();File out=new File(d,"Mizanul-Masail.apk");try(InputStream i=new FileInputStream(MainActivity.this.getApplicationInfo().sourceDir);OutputStream o=new FileOutputStream(out)){byte[] b=new byte[16384];int l;while((l=i.read(b))>0)o.write(b,0,l);}android.net.Uri u=androidx.core.content.FileProvider.getUriForFile(MainActivity.this,MainActivity.this.getPackageName()+".fileprovider",out);Intent s=new Intent(Intent.ACTION_SEND);String txt="Assalamu'alaikum Wr. Wb.\n\nPara santri, asatidz, dan sahabat pencinta ilmu, kini semakin ringan dalam menelusuri rujukan di antara tumpukan kitab kuning saat muthala'ah atau menyiapkan bahan bahtsul masail.\n\nSilakan pasang aplikasi Mizanul Masail ini (gratis & pencarian kitab berjalan offline tanpa kuota internet). Memuat 9.213 halaman kitab kuning muktabar (4 madzhab, tafsir, hadis, tasawuf, nahwu sharaf) lengkap dengan terjemah dan rumusan terstruktur, tetap dalam bingkai tashih para kiai.\n\nAplikasi ini 100% AMAN dan bebas iklan — murni wakaf teknologi untuk khidmat keilmuan umat.\n\nCara Pasang di HP:\n1. Klik file Mizanul-Masail.apk di bawah ini.\n2. Jika muncul pemberitahuan standar dari HP, cukup tekan Tetap Instal / Izinkan.\n\nSilakan disalin, dibagikan, dan diperbanyak demi syiar ilmu.\n\nWassalamu'alaikum Wr. Wb."; android.content.ClipboardManager cm=(android.content.ClipboardManager)MainActivity.this.getSystemService(Context.CLIPBOARD_SERVICE); if(cm!=null)cm.setPrimaryClip(android.content.ClipData.newPlainText("MizanulMasail",txt)); Toast.makeText(MainActivity.this,"Pesan pengiring tersalin! Tinggal Tempel di keterangan WA jika belum muncul otomatis.",Toast.LENGTH_LONG).show(); s.setType("*/*"); s.putExtra(Intent.EXTRA_STREAM,u); s.putExtra(Intent.EXTRA_TEXT,txt); String txt = "Assalamu'alaikum Wr. Wb.\n\nPara santri, asatidz, dan sahabat pencinta ilmu, kini semakin ringan dalam menelusuri rujukan di antara tumpukan kitab kuning saat muthala'ah atau menyiapkan bahan bahtsul masail.\n\nSilakan pasang aplikasi Mizanul Masail ini (gratis & pencarian kitab berjalan offline tanpa kuota internet). Memuat 9.213 halaman kitab kuning muktabar (4 madzhab, tafsir, hadis, tasawuf, nahwu sharaf) lengkap dengan terjemah dan rumusan terstruktur, tetap dalam bingkai tashih para kiai.\n\nAplikasi ini 100% AMAN dan bebas iklan — murni wakaf teknologi untuk khidmat keilmuan umat.\n\nCara Pasang di HP:\n1. Klik file Mizanul-Masail.apk di bawah ini.\n2. Jika muncul pemberitahuan standar dari HP, cukup tekan Tetap Instal / Izinkan.\n\nSilakan disalin, dibagikan, dan diperbanyak demi syiar ilmu.\n\nWassalamu'alaikum Wr. Wb."; s.putExtra(Intent.EXTRA_TEXT, txt); s.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);MainActivity.this.startActivity(Intent.createChooser(s,"Bagikan Mizanul Masail"));}catch(Exception e){Toast.makeText(MainActivity.this,"Gagal menyiapkan file APK",Toast.LENGTH_SHORT).show();}});} @JavascriptInterface public void cetakPdf() {
            runOnUiThread(() -> { PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE); pm.print("Bahtsul Masail", webView.createPrintDocumentAdapter("BM-Teknokarya"), new PrintAttributes.Builder().build()); });
        }
    }
    @Override protected void onActivityResult(int req, int res, Intent d) {
        super.onActivityResult(req, res, d); if (req == 102 && res == RESULT_OK && d != null) { ArrayList<String> r = d.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS); if (r != null && !r.isEmpty()) { String am = r.get(0).replace("'", "\\'"); runOnUiThread(() -> webView.evaluateJavascript("terimaHasilSuara('" + am + "')", null)); } }
    }
    static class DatabaseHelper extends SQLiteOpenHelper {
        DatabaseHelper(Context c) { super(c, "bahtsul_masail.db", null, 1); }
        @Override public void onCreate(SQLiteDatabase db) { db.execSQL("CREATE TABLE arsip (id INTEGER PRIMARY KEY AUTOINCREMENT, pertanyaan TEXT, mode TEXT, jawaban TEXT, tanggal INTEGER)"); }
        @Override public void onUpgrade(SQLiteDatabase db, int o, int n) {}
    }
}
