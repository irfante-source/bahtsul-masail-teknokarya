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
import androidx.appcompat.app.AppCompatActivity;
import org.json.*;
import java.io.*;
import java.util.ArrayList;

public class MainActivity extends AppCompatActivity {
    private WebView webView;
    private DatabaseHelper dbHelper;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        copyTuratsDb();
        dbHelper = new DatabaseHelper(this);
        webView = new WebView(this);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(new WebChromeClient());
        webView.addJavascriptInterface(new AndroidBridge(), "AndroidBridge");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    private void copyTuratsDb() {
        File dbFile = getDatabasePath("kitab_turats.db");
        if (dbFile.exists() && dbFile.length() > 10000) return;
        dbFile.getParentFile().mkdirs();
        try (InputStream is = getAssets().open("kitab_turats.db");
             OutputStream os = new FileOutputStream(dbFile)) {
            byte[] buf = new byte[8192];
            int len;
            while ((len = is.read(buf)) > 0) os.write(buf, 0, len);
        } catch (Exception e) { e.printStackTrace(); }
    }

    public class AndroidBridge {
        @JavascriptInterface
        public String getAppMode() { return BuildConfig.APP_MODE; }

        @JavascriptInterface
        public String cariKitabLokal(String rawKeywords, String kategori) {
            JSONArray res = new JSONArray();
            File dbFile = getDatabasePath("kitab_turats.db");
            if (!dbFile.exists() || rawKeywords == null) return res.toString();
            String clean = rawKeywords.replaceAll("[^\\p{IsArabic}\\s]", " ").trim();
            if (clean.isEmpty()) return res.toString();
            String ftsQuery = clean.replaceAll("\\s+", " OR ");
            SQLiteDatabase db = null;
            Cursor c = null;
            try {
                db = SQLiteDatabase.openDatabase(dbFile.getPath(), null, SQLiteDatabase.OPEN_READONLY);
                String sql = "SELECT k.kitab, k.level_tarjih, k.halaman, k.teks_arab " +
                             "FROM kitab_isi k JOIN kitab_fts f ON k.id = f.rowid " +
                             "WHERE kitab_fts MATCH ? " +
                             "ORDER BY k.level_tarjih ASC, bm25(kitab_fts) ASC LIMIT 6";
                c = db.rawQuery(sql, new String[]{ftsQuery});
                while (c.moveToNext()) {
                    JSONObject o = new JSONObject();
                    o.put("kitab", c.getString(0));
                    o.put("level", c.getInt(1));
                    o.put("halaman", c.getInt(2));
                    o.put("teks_arab", c.getString(3));
                    res.put(o);
                }
            } catch (Exception e) { e.printStackTrace(); }
            finally {
                if (c != null) c.close();
                if (db != null) db.close();
            }
            return res.toString();
        }

        @JavascriptInterface
        public void startVoiceInput() {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 101);
                } else {
                    Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
                    startActivityForResult(i, 102);
                }
            });
        }

        @JavascriptInterface
        public boolean simpanArsip(String p, String m, String j) {
            try {
                SQLiteDatabase db = dbHelper.getWritableDatabase();
                ContentValues v = new ContentValues();
                v.put("pertanyaan", p); v.put("mode", m); v.put("jawaban", j);
                v.put("tanggal", System.currentTimeMillis());
                return db.insert("arsip", null, v) != -1;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public String ambilSemuaArsip() {
            JSONArray arr = new JSONArray();
            Cursor c = dbHelper.getReadableDatabase().rawQuery("SELECT id, pertanyaan, mode, jawaban, tanggal FROM arsip ORDER BY id DESC", null);
            while (c.moveToNext()) {
                try {
                    JSONObject o = new JSONObject();
                    o.put("id", c.getLong(0)); o.put("pertanyaan", c.getString(1));
                    o.put("mode", c.getString(2)); o.put("jawaban", c.getString(3));
                    o.put("tanggal", c.getLong(4));
                    arr.put(o);
                } catch (Exception ignored) {}
            }
            c.close();
            return arr.toString();
        }

        @JavascriptInterface
        public void cetakPdf() {
            runOnUiThread(() -> {
                PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                pm.print("Bahtsul Masail", webView.createPrintDocumentAdapter("BM-Teknokarya"), new PrintAttributes.Builder().build());
            });
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 102 && res == RESULT_OK && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            if (r != null && !r.isEmpty()) {
                String aman = r.get(0).replace("'", "\\'");
                runOnUiThread(() -> webView.evaluateJavascript("terimaHasilSuara('" + aman + "')", null));
            }
        }
    }

    static class DatabaseHelper extends SQLiteOpenHelper {
        DatabaseHelper(Context c) { super(c, "bahtsul_masail.db", null, 1); }
        @Override public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE arsip (id INTEGER PRIMARY KEY AUTOINCREMENT, pertanyaan TEXT, mode TEXT, jawaban TEXT, tanggal INTEGER)");
        }
        @Override public void onUpgrade(SQLiteDatabase db, int o, int n) {}
    }
}