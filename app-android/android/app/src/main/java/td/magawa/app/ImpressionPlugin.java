package td.magawa.app;

import android.content.Context;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Impression d'un PDF déjà écrit sur le téléphone : ouvre la boîte d'impression
 * d'Android (imprimante Wi-Fi / Bluetooth, ou « Enregistrer au format PDF »).
 */
@CapacitorPlugin(name = "Impression")
public class ImpressionPlugin extends Plugin {

    @PluginMethod
    public void imprimerPdf(PluginCall call) {
        String chemin = call.getString("chemin");
        String titre = call.getString("titre", "Document");
        if (chemin == null) { call.reject("Chemin manquant"); return; }
        if (chemin.startsWith("file://")) chemin = chemin.substring(7);
        final File f = new File(chemin);
        if (!f.exists()) { call.reject("Fichier introuvable"); return; }
        final String t = titre;
        getActivity().runOnUiThread(() -> {
            try {
                PrintManager pm = (PrintManager) getContext().getSystemService(Context.PRINT_SERVICE);
                pm.print(t, new AdaptateurPdf(f, t), new PrintAttributes.Builder().build());
                call.resolve(new JSObject());
            } catch (Exception e) {
                call.reject(e.getMessage() == null ? "Impression impossible" : e.getMessage());
            }
        });
    }

    /** Envoie le PDF tel quel à l'imprimante (aucune mise en page à refaire). */
    static class AdaptateurPdf extends PrintDocumentAdapter {
        private final File fichier; private final String titre;
        AdaptateurPdf(File f, String t) { fichier = f; titre = t; }

        @Override
        public void onLayout(PrintAttributes o, PrintAttributes n, CancellationSignal cs, LayoutResultCallback cb, Bundle extras) {
            if (cs.isCanceled()) { cb.onLayoutCancelled(); return; }
            cb.onLayoutFinished(new PrintDocumentInfo.Builder(titre + ".pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).build(), true);
        }

        @Override
        public void onWrite(PageRange[] pages, ParcelFileDescriptor dest, CancellationSignal cs, WriteResultCallback cb) {
            try (InputStream in = new FileInputStream(fichier);
                 OutputStream out = new FileOutputStream(dest.getFileDescriptor())) {
                byte[] buf = new byte[16 * 1024]; int k;
                while ((k = in.read(buf)) > 0) { if (cs.isCanceled()) { cb.onWriteCancelled(); return; } out.write(buf, 0, k); }
                cb.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
            } catch (Exception e) {
                cb.onWriteFailed(e.getMessage());
            }
        }
    }
}
