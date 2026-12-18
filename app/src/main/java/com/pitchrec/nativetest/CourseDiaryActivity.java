package com.pitchrec.nativetest;

import android.app.Activity;
import android.os.Bundle;
import android.view.ViewGroup;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

// 📔 DZIENNIK KURSU — strona newspeech-backend /dziennik/ (ta sama co w przegladarce, np. na iPhonie) w WebView.
// Logowanie: token NS w adresie (#t=…, czesc po # nie trafia na serwer). Osobny proces jak mapa i test DISC,
// zeby WebView nie wplywal na nagrywanie w tle.
public class CourseDiaryActivity extends Activity {

    private WebView web;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try { WebView.setDataDirectorySuffix("cdiary"); } catch (Throwable e) { }
        }
        FrameLayout root = new FrameLayout(this);
        root.setFitsSystemWindows(true);
        try { web = new WebView(this); }
        catch (Throwable e) {
            android.widget.Toast.makeText(this, L.t("Dziennik kursu wymaga aktualnego „Android System WebView” (Sklep Play)."), android.widget.Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        root.addView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
        if (android.os.Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, this::back);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);   // tryb dziecka i logowanie zapamietane na stronie
        s.setMediaPlaybackRequiresUserGesture(false);   // 🎧 mały odtwarzacz YouTube w dzienniku
        final FrameLayout rootF = root;
        web.setWebChromeClient(new android.webkit.WebChromeClient() {   // pełny ekran filmu z odtwarzacza
            android.view.View full; CustomViewCallback cb;
            @Override public void onShowCustomView(android.view.View v, CustomViewCallback c) {
                if (full != null) { c.onCustomViewHidden(); return; }
                full = v; cb = c; v.setBackgroundColor(0xFF000000);
                rootF.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            }
            @Override public void onHideCustomView() {
                if (full == null) return; rootF.removeView(full); full = null;
                if (cb != null) { try { cb.onCustomViewHidden(); } catch (Exception e) { } cb = null; }
            }
        });
        final String base = Fx.WORKER + "/dziennik/";
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url.startsWith(base)) return false;
                if (url.startsWith("http")) {   // materialy (YouTube, PDF) — w przegladarce
                    try { startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))); } catch (Exception e) { }
                    return true;
                }
                return false;
            }
        });
        String t = getIntent().getStringExtra("token"), e = getIntent().getStringExtra("email");
        String lg = L.lang(); // 🌍 dziennik w języku wybranym w aplikacji
        String h = t != null && e != null ? "#t=" + android.net.Uri.encode(t) + "&e=" + android.net.Uri.encode(e) + "&s=new&l=" + lg : "#l=" + lg;
        web.loadUrl(base + h);
    }

    private void back() {
        if (web != null && web.canGoBack()) web.goBack(); else finish();
    }

    @Override
    public void onBackPressed() { back(); }

    @Override
    public boolean onKeyDown(int keyCode, android.view.KeyEvent event) {
        if (keyCode == android.view.KeyEvent.KEYCODE_BACK) { back(); return true; }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    protected void onDestroy() {
        if (web != null) { web.destroy(); web = null; }
        super.onDestroy();
    }
}
