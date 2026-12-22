package com.pitchrec.nativetest;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.io.File;
import java.util.Calendar;
import java.util.Locale;

// Opis nagrania (jak rekord w IndexedDB w PitchRec): kategoria, system, emocje, notatka,
// imie kursanta, GPS, status wysylki do NS. Trzymany w SharedPreferences, kluczem jest
// nazwa pliku (przy zmianie nazwy opis jest przenoszony).
public class RecMeta {

    public String cat = "";     // kategoria (pusta = "bez opisu")
    public String sys = "";     // System Nowej Mowy (Basic/U1/...)
    public int emotion = 0;     // 1-5 gwiazdek, 0 = brak
    public String note = "";
    public String name = "";    // imie kursanta
    public double lat = Double.NaN, lon = Double.NaN;
    public String ns = "";      // "" | "sent" | "error"
    public String nsRecordId = "";
    public String fixRecordId = ""; // nagranie jest POPRAWKA rekordu NS o tym ID (PUT bez limitu)
    public String fixSys = "";      // poprawka MUSI byc w tym samym systemie mowy co oryginal
    public String special = "";     // zadanie specjalne (kategoria Special) — pelna nazwa z SpecialTasks
    public boolean gpsApprox = false; // pozycja przybliżona (z adresu internetowego — tablet bez GPS)
    public String contactId = "", contactName = ""; // 📞 Phone do Kursanta: osoba z listy (id kursanta w NS)
    public boolean callLogged = false;               // zapisane w workerze (trener widzi, do kogo dzwonił)
    public String descSent = "";                     // opis, który już poszedł do NS (pole description) — trener widzi go w panelu

    public static final String[] EMOTION_LABELS = {"", "luz", "komfortowo", "neutralnie", "niekomfortowo", "stres"};
    public static final String[] SYS_LEVELS = {"Basic", "U1", "U1K", "FIX", "K1", "K2", "Full"};

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("rec_meta", Context.MODE_PRIVATE);
    }

    public boolean hasGps() { return !Double.isNaN(lat) && !Double.isNaN(lon); }

    public static RecMeta load(Context c, String fileName) {
        RecMeta m = new RecMeta();
        String js = sp(c).getString(fileName, null);
        if (js != null) {
            try {
                JSONObject o = new JSONObject(js);
                m.cat = o.optString("cat", "");
                m.sys = o.optString("sys", "");
                m.emotion = o.optInt("emo", 0);
                m.note = o.optString("note", "");
                m.name = o.optString("name", "");
                m.lat = o.optDouble("lat", Double.NaN);
                m.lon = o.optDouble("lon", Double.NaN);
                m.ns = o.optString("ns", "");
                m.nsRecordId = o.optString("nsId", "");
                m.fixRecordId = o.optString("fixId", "");
                m.fixSys = o.optString("fixSys", "");
                m.special = o.optString("special", "");
                m.gpsApprox = o.optBoolean("gpsA", false);
                m.contactId = o.optString("cId", "");
                m.contactName = o.optString("cName", "");
                m.callLogged = o.optBoolean("cLog", false);
                m.descSent = o.optString("dSent2", "");
            } catch (Exception e) { /* uszkodzony wpis — traktujemy jak brak opisu */ }
        }
        // Zgodnosc: nagrania wyslane przed wprowadzeniem opisow (lista "ns_sent_files")
        if (m.ns.isEmpty()) {
            java.util.Set<String> old = c.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
                    .getStringSet("ns_sent_files", null);
            if (old != null && old.contains(fileName)) m.ns = "sent";
        }
        return m;
    }

    public void save(Context c, String fileName) {
        try {
            JSONObject o = new JSONObject();
            o.put("cat", cat);
            o.put("sys", sys);
            o.put("emo", emotion);
            o.put("note", note);
            o.put("name", name);
            if (hasGps()) { o.put("lat", lat); o.put("lon", lon); }
            o.put("ns", ns);
            o.put("nsId", nsRecordId);
            o.put("fixId", fixRecordId);
            o.put("fixSys", fixSys);
            o.put("special", special);
            if (gpsApprox) o.put("gpsA", true);
            if (!contactId.isEmpty()) o.put("cId", contactId);
            if (!contactName.isEmpty()) o.put("cName", contactName);
            if (callLogged) o.put("cLog", true);
            if (!descSent.isEmpty()) o.put("dSent2", descSent);
            sp(c).edit().putString(fileName, o.toString()).apply();
        } catch (Exception e) { /* ignorowane */ }
    }

    /** nazwy wszystkich plików z zapisanym opisem */
    public static java.util.Set<String> allNames(Context c) { return new java.util.HashSet<>(sp(c).getAll().keySet()); }

    public static void delete(Context c, String fileName) {
        sp(c).edit().remove(fileName).apply();
    }

    // Nazwa pliku DOKLADNIE jak w PitchRec:
    // Kategoria_26-wrzesien-2026-(21h-3m-5s)-U1-komfortowo_GPS52.12345_21.00012.wav
    private static final String[] MONTHS = {"styczeń", "luty", "marzec", "kwiecień", "maj", "czerwiec",
            "lipiec", "sierpień", "wrzesień", "październik", "listopad", "grudzień"};

    // etykieta miejsca w nazwie (ustawiana przy zmianie nazwy): "_dom", "_teren-1.2km", "_bezGPS"
    public transient String placeWord = "";

    public String buildFileName(long timeMs, String ext) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(timeMs);
        String catPart = (cat != null && !cat.isEmpty()) ? cat : "bez-kategorii";
        catPart = catPart.replaceAll("[^a-zA-Z0-9ąćęłńóśźżĄĆĘŁŃÓŚŹŻ\\-]", "-");
        if (catPart.length() > 20) catPart = catPart.substring(0, 20);
        String datePart = cal.get(Calendar.DAY_OF_MONTH) + "-" + MONTHS[cal.get(Calendar.MONTH)] + "-" + cal.get(Calendar.YEAR)
                + "-(" + cal.get(Calendar.HOUR_OF_DAY) + "h-" + cal.get(Calendar.MINUTE) + "m-" + cal.get(Calendar.SECOND) + "s)";
        String sysWord = sys == null ? "" : sys.replaceAll("[^a-zA-Z0-9]", "");
        String emoWord = (emotion > 0 && emotion < EMOTION_LABELS.length) ? EMOTION_LABELS[emotion] : "";
        String gpsWord = hasGps() ? String.format(Locale.US, "_GPS%.5f_%.5f", lat, lon) : "";
        String spWord = "Special".equals(cat) ? SpecialTasks.codeTag(special) : "";
        return catPart + "_" + datePart + (sysWord.isEmpty() ? "" : "-" + sysWord)
                + (emoWord.isEmpty() ? "" : "-" + emoWord) + (spWord.isEmpty() ? "" : "-" + spWord) + gpsWord
                + (placeWord == null ? "" : placeWord) + ext;
    }

    // Zmienia nazwe pliku na nowa (wg opisu) i przenosi opis. Zwraca nowy plik (albo stary,
    // jesli zmiana nazwy sie nie udala).
    public static File renameWithMeta(Context c, File f, RecMeta m) {
        String ext = f.getName().toLowerCase(Locale.ROOT).endsWith(".mp3") ? ".mp3" : ".wav";
        // GPS z czasu nagrania do metadanych pliku + etykieta miejsca w nazwie (dla trenera)
        if (m.hasGps()) {
            GpsTag.write(f, m.lat, m.lon);
            int d = HomeGps.distance(c, m.lat, m.lon);
            // przybliżona pozycja (z adresu internetowego) — nie wiemy, czy dom czy teren
            m.placeWord = m.gpsApprox ? "_okolica" : d < 0 ? "" : d < HomeGps.RADIUS_M ? "_dom" : String.format(Locale.US, "_teren-%.1fkm", d / 1000.0);
        } else m.placeWord = "_bezGPS";
        String base = m.buildFileName(f.lastModified(), "");
        File dest = new File(f.getParentFile(), base + ext);
        int n = 1;
        while (dest.exists() && !dest.equals(f)) {
            dest = new File(f.getParentFile(), base + "_" + n + ext);
            n++;
        }
        if (!dest.equals(f) && f.renameTo(dest)) {
            LocalTempo.renamed(c, f.getName(), dest.getName());
            delete(c, f.getName());
            m.save(c, dest.getName());
            return dest;
        }
        m.save(c, f.getName());
        return f;
    }
}
