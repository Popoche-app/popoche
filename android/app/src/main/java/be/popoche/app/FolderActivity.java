package be.popoche.app;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.google.androidbrowserhelper.trusted.LauncherActivity;
import org.json.JSONException;
import org.json.JSONObject;

// Le folder d'un magasin en haut, la liste de courses en bas (assets/panneau.html) :
// popoche://folder?u=<adresse https du folder>&d=<la liste, préparée par Popoche>.
// À la fin, les promos notées repartent dans Popoche par l'adresse (« #promos=… », après le # : jamais envoyé à un serveur).
public class FolderActivity extends Activity {
    private static final String POPOCHE = "https://popoche-app.github.io/popoche/?apk=21";
    private static final int VERT = Color.rgb(20, 104, 69);

    private WebView folder, liste;
    private LinearLayout racine;
    private TextView site;
    private String donnees = "";
    private float part = 0.5f;          // la part de l'écran donnée au folder
    private boolean clavier, termine;

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        Uri lien = getIntent() == null ? null : getIntent().getData();
        boolean lisible = lien != null && lien.isHierarchical();
        String u = lisible ? lien.getQueryParameter("u") : null, d = lisible ? lien.getQueryParameter("d") : null;
        if (!pageWeb(u) || d == null) { finish(); return; }
        boolean sombre;
        String autre;
        try {
            JSONObject o = new JSONObject(d);
            sombre = o.optBoolean("sombre");
            autre = o.getJSONObject("t").optString("navigateur");
        } catch (JSONException e) { finish(); return; }
        donnees = d;
        construire(sombre ? Color.rgb(18, 24, 21) : Color.rgb(245, 243, 238), autre);
        folder.loadUrl(u);
        liste.loadUrl("file:///android_asset/panneau.html");
    }

    private static boolean pageWeb(String u) {
        if (u == null) return false;
        Uri a = Uri.parse(u);
        return "https".equalsIgnoreCase(a.getScheme()) && a.getHost() != null;
    }

    @SuppressLint({"SetJavaScriptEnabled", "ClickableViewAccessibility"})
    @SuppressWarnings("deprecation")
    private void construire(int fond, String autre) {
        getWindow().setStatusBarColor(VERT);
        racine = new LinearLayout(this);
        racine.setOrientation(LinearLayout.VERTICAL);
        racine.setBackgroundColor(VERT);

        folder = new WebView(this);
        WebSettings s = folder.getSettings();
        s.setJavaScriptEnabled(true);       // les folders des magasins ne marchent pas sans
        s.setDomStorageEnabled(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setBuiltInZoomControls(true);     // agrandir avec deux doigts
        s.setDisplayZoomControls(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        folder.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                return !pageWeb(r.getUrl().toString()) && !"about".equals(r.getUrl().getScheme());   // ni appel, ni autre appli
            }
            @Override
            public void onPageStarted(WebView v, String url, Bitmap f) { montrerSite(url); }
            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail x) { finish(); return true; }
        });
        // un folder en PDF : le navigateur du téléphone sait le montrer
        folder.setDownloadListener((url, a, b, c, n) -> navigateur(url));

        LinearLayout barre = new LinearLayout(this);
        barre.setGravity(Gravity.CENTER_VERTICAL);
        barre.setBackgroundColor(VERT);
        barre.setPadding(dp(14), 0, dp(14), 0);
        site = texte("", 14);
        barre.addView(site, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView poignee = texte("⇕", 24);
        poignee.setGravity(Gravity.CENTER);
        barre.addView(poignee, new LinearLayout.LayoutParams(dp(56), ViewGroup.LayoutParams.MATCH_PARENT));
        TextView dehors = texte(autre + " ↗", 14);
        dehors.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        dehors.setOnClickListener(v -> navigateur(folder.getUrl()));
        barre.addView(dehors, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        // glisser la barre : plus de folder ou plus de liste
        barre.setOnTouchListener((v, e) -> {
            if (e.getActionMasked() == MotionEvent.ACTION_MOVE) {
                int[] coin = new int[2];
                racine.getLocationOnScreen(coin);
                float h = racine.getHeight() - racine.getPaddingTop() - racine.getPaddingBottom();
                if (h > 0) part = Math.max(0.2f, Math.min(0.8f, (e.getRawY() - coin[1] - racine.getPaddingTop()) / h));
                partager();
            }
            return true;
        });

        liste = new WebView(this);
        liste.setBackgroundColor(fond);
        liste.getSettings().setJavaScriptEnabled(true);
        liste.getSettings().setAllowContentAccess(false);
        liste.addJavascriptInterface(new Pont(), "pont");   // seulement dans notre page, jamais dans celle du magasin
        liste.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) { return true; }
            @Override
            public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail x) { finish(); return true; }
        });

        racine.addView(folder, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        racine.addView(barre, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
        racine.addView(liste, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        // Android 15 dessine sous les barres du téléphone : on s'en écarte (et du clavier)
        racine.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i.consumeSystemWindowInsets();
        });
        setContentView(racine);
        partager();
    }

    private void partager() {
        float p = clavier ? Math.min(part, 0.3f) : part;
        ((LinearLayout.LayoutParams) folder.getLayoutParams()).weight = p;
        ((LinearLayout.LayoutParams) liste.getLayoutParams()).weight = 1 - p;
        racine.requestLayout();
    }

    private void montrerSite(String url) {
        String h = url == null ? null : Uri.parse(url).getHost();
        site.setText(h == null ? "" : h.replaceFirst("^www\\.", ""));
    }

    private TextView texte(String t, int taille) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(Color.WHITE);
        v.setTextSize(taille);
        v.setGravity(Gravity.CENTER_VERTICAL);
        v.setSingleLine(true);
        return v;
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private void navigateur(String url) {
        if (!pageWeb(url)) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (RuntimeException e) { /* pas de navigateur */ }
    }

    // (Android 16 n'appelle plus onBackPressed sans enableOnBackInvokedCallback="false" dans le manifeste)
    // le bouton retour : la page d'avant dans le folder, sinon on termine en gardant ce qui est noté
    @Override
    public void onBackPressed() {
        if (folder == null || liste == null) finish();
        else if (folder.canGoBack()) folder.goBack();
        else liste.evaluateJavascript("window.terminer ? (terminer(), 1) : 0", r -> { if (!"1".equals(r)) finish(); });
    }

    @Override
    protected void onDestroy() {
        for (WebView w : new WebView[]{folder, liste}) {
            if (w == null) continue;
            racine.removeView(w);
            w.destroy();
        }
        super.onDestroy();
    }

    // rien de noté : on retrouve Popoche comme on l'a laissée ; sinon elle se rouvre avec les promos (une seule fenêtre à la fois)
    private void fermer(String promos) {
        if (termine) return;
        termine = true;
        if (promos != null && !promos.isEmpty()) {
            startActivity(new Intent(this, LauncherActivity.class).setAction(Intent.ACTION_VIEW)
                    .setData(Uri.parse(POPOCHE + "#promos=" + Uri.encode(promos)))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        }
        finish();
    }

    private class Pont {
        @JavascriptInterface
        public String donnees() { return donnees; }
        @JavascriptInterface
        public void fini(String promos) { runOnUiThread(() -> fermer(promos)); }
        @JavascriptInterface
        public void clavier(boolean oui) { runOnUiThread(() -> { clavier = oui; if (!termine) partager(); }); }
    }
}
