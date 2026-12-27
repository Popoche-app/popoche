package be.popoche.app;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

// Ouvre l'appli d'un magasin depuis Popoche : popoche://appli/<paquet>. Pas installée : sa fiche dans le Play Store.
public class LancerActivity extends Activity {
    // Seulement ces applis-là : aucune page web ne peut s'en servir pour en ouvrir une autre.
    // Même liste que <queries> (AndroidManifest.xml) et APPLIS_MAG (index.html de Popoche).
    private static final Set<String> APPLIS = new HashSet<>(Arrays.asList(
            "be.colruyt.xtra",
            "be.delhaize.my",
            "be.carrefour.singleapp",
            "com.lidl.eci.lidlplus",
            "be.aldi.android",
            "fr.stime.mcommerce",
            "com.icemobile.albertheijn",
            "com.jumbo.jumbo",
            "com.picard.catalogue",
            "de.mixmarkt.kundenapp",
            "lu.cactus.cactusapplication",
            "delhaize.lu",
            "lu.aldi.android",
            "com.infomil.bill",
            "com.auchan.android",
            "com.carrefour.fid.android",
            "fr.magasinsu.app",
            "fr.aldi.android",
            "com.mousquetaires.netto",
            "com.grandfrais.app",
            "snapp.snappfid.monoprix",
            "de.aldiNord.android",
            "com.kaufland.Kaufland",
            "de.rewe.app.mobile",
            "de.edeka.genuss",
            "com.valuephone.vpnetto",
            "de.penny.app",
            "de.online.norma"));

    @Override
    protected void onCreate(Bundle etat) {
        super.onCreate(etat);
        Uri lien = getIntent() == null ? null : getIntent().getData();
        String paquet = lien == null ? null : lien.getLastPathSegment();
        if (paquet != null && APPLIS.contains(paquet)) ouvrir(paquet);
        finish();   // rien à montrer : obligatoire ici avec Theme.NoDisplay
    }

    private void ouvrir(String paquet) {
        Intent appli = getPackageManager().getLaunchIntentForPackage(paquet);
        if (appli != null && lancer(appli)) return;
        if (lancer(new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + paquet)))) return;
        lancer(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + paquet)));
    }

    private boolean lancer(Intent i) {
        try {
            startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException e) {   // appli absente, désactivée ou protégée
            return false;
        }
    }
}
