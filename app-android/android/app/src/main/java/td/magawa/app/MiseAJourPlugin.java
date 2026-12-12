package td.magawa.app;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Mise à jour depuis l'application : télécharge la nouvelle version (APK)
 * puis ouvre l'installateur d'Android. L'utilisateur confirme l'installation.
 */
@CapacitorPlugin(name = "MiseAJour")
public class MiseAJourPlugin extends Plugin {

    /** L'appli a-t-elle le droit d'installer des mises à jour ? (Android 8+) */
    @PluginMethod
    public void peutInstaller(PluginCall call) {
        JSObject r = new JSObject();
        r.put("ok", autorise());
        call.resolve(r);
    }

    /** Ouvre le réglage « Installer des applis inconnues » pour MAGAZA */
    @PluginMethod
    public void ouvrirAutorisation(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        }
        call.resolve();
    }

    @PluginMethod
    public void installer(PluginCall call) {
        String url = call.getString("url");
        if (url == null || !url.startsWith("https://")) {
            call.reject("Adresse de mise à jour invalide");
            return;
        }
        new Thread(() -> {
            HttpURLConnection c = null;
            try {
                File dir = new File(getContext().getCacheDir(), "maj");
                dir.mkdirs();
                File apk = new File(dir, "magaza.apk");
                if (apk.exists()) apk.delete();

                // suit les redirections (GitHub → serveur de fichiers)
                URL u = new URL(url);
                for (int n = 0; n < 6; n++) {
                    c = (HttpURLConnection) u.openConnection();
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(20000);
                    c.setReadTimeout(30000);
                    int code = c.getResponseCode();
                    if (code >= 300 && code < 400) {
                        String loc = c.getHeaderField("Location");
                        c.disconnect();
                        u = new URL(u, loc);
                        if (!"https".equals(u.getProtocol())) throw new Exception("Redirection non sécurisée");
                        continue;
                    }
                    if (code != 200) throw new Exception("Serveur : erreur " + code);
                    break;
                }

                long total = c.getContentLengthLong();
                long recu = 0;
                int dernier = -1;
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(apk)) {
                    byte[] buf = new byte[64 * 1024];
                    int k;
                    while ((k = in.read(buf)) > 0) {
                        out.write(buf, 0, k);
                        recu += k;
                        int pc = total > 0 ? (int) (recu * 100 / total) : -1;
                        if (pc != dernier) {
                            dernier = pc;
                            JSObject p = new JSObject();
                            p.put("pc", pc);
                            p.put("recu", recu);
                            notifyListeners("progres", p);
                        }
                    }
                }

                if (!autorise()) {
                    JSObject r = new JSObject();
                    r.put("permission", true);
                    call.resolve(r);
                    return;
                }
                lancer(apk);
                call.resolve(new JSObject());
            } catch (Exception e) {
                call.reject(e.getMessage() == null ? "Téléchargement impossible" : e.getMessage());
            } finally {
                if (c != null) c.disconnect();
            }
        }).start();
    }

    /** Relance l'installation du fichier déjà téléchargé (après avoir donné l'autorisation) */
    @PluginMethod
    public void relancer(PluginCall call) {
        File apk = new File(new File(getContext().getCacheDir(), "maj"), "magaza.apk");
        if (!apk.exists()) {
            call.reject("Fichier absent, recommencez la mise à jour");
            return;
        }
        if (!autorise()) {
            JSObject r = new JSObject();
            r.put("permission", true);
            call.resolve(r);
            return;
        }
        lancer(apk);
        call.resolve(new JSObject());
    }

    private boolean autorise() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || getContext().getPackageManager().canRequestPackageInstalls();
    }

    private void lancer(File apk) {
        Uri uri = FileProvider.getUriForFile(getContext(), getContext().getPackageName() + ".fileprovider", apk);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        getContext().startActivity(i);
    }
}
