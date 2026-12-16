package com.pitchrec.nativetest;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// STATYSTYKI — jak zakladka STATS w PitchRec:
//  • HARMONOGRAM: ile brakuje do kiedy, w ktorych kategoriach, tempo, pomysl na nagranie,
//    motywacja wg pory dnia
//  • 🎯 CO POPRAWIC: elementy techniki z ostatniej oceny trenera
//  • 💡 INSPIRACJE NA DZIS: miejsca w poblizu (OpenStreetMap) z pomyslem na rozmowe
//  • podsumowanie tygodnia, aktywnosc, ocena trenera, nagrania wg kategorii
//  • 🏆 pelna lista osiagniec (40 odznak)
public class StatsPage {

    public interface Host { String token(); String email(); boolean isCurrent(); default void openInbox(TrainerInbox.Ev e) { } }

    private final Activity a;
    private final LinearLayout root;
    private final Host host;
    private final float d;
    private int todayCount = 0;

    public StatsPage(Activity a, LinearLayout root, Host host) {
        this.a = a;
        this.root = root;
        this.host = host;
        this.d = a.getResources().getDisplayMetrics().density;
    }

    private static class Rec { long time; String cat; int emo; }

    public void render() {
        root.removeAllViews();
        TextView t = Ui.text(a, L.t("STATYSTYKI"), 18f, R.color.pr_muted);
        t.setLetterSpacing(0.3f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, 0, 0, (int) (12 * d));
        root.addView(t);

        List<Rec> local = new ArrayList<>();
        File[] files = a.getFilesDir().listFiles((dir, n) -> n.endsWith(".wav") || n.endsWith(".mp3"));
        String todayKey = dayKey(System.currentTimeMillis());
        if (files != null) for (File f : files) {
            RecMeta mm = RecMeta.load(a, f.getName());
            Rec r = new Rec(); r.time = f.lastModified(); r.cat = mm.cat; r.emo = mm.emotion; local.add(r);
            if (dayKey(r.time).equals(todayKey)) todayCount++;
        }

        // Wersja Google Play bez konta (pelna wersja): wszystko z nagran na telefonie, bez trenera
        if (Access.localMode(a)) { renderLocal(local); return; }

        // ZAKLADKI: 📅 PLAN (od trenera, harmonogram, telefony, zadania) | 📊 STATYSTYKI (liczby, osiagniecia)
        android.content.SharedPreferences sp = a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE);
        final boolean plan = !"stats".equals(sp.getString("stats_tab", "plan"));
        LinearLayout tabs = Ui.row(a);
        int unreadPlan = TrainerInbox.unread(a, TrainerInbox.T_CALLS, TrainerInbox.T_LIST);
        String[][] tdef = {{"plan", "📅 " + L.t("PLAN") + (unreadPlan > 0 ? "  •" + unreadPlan : "")}, {"stats", "📊 " + L.t("STATYSTYKI")}};
        for (String[] td : tdef) {
            boolean on = td[0].equals(plan ? "plan" : "stats");
            TextView tb = Ui.text(a, td[1], 13f, on ? R.color.pr_bg : R.color.pr_text);
            tb.setTypeface(Typeface.DEFAULT_BOLD);
            tb.setGravity(Gravity.CENTER);
            tb.setPadding(0, (int) (10 * d), 0, (int) (10 * d));
            int ac = Ui.col(a, R.color.pr_accent);
            tb.setBackground(Ui.rounded(on ? ac : 0x00000000, ac, d, 10 * d));
            tb.setOnClickListener(v -> { sp.edit().putString("stats_tab", td[0]).apply(); render(); });
            tabs.addView(tb, Ui.weight(1f, 6 * d));
        }
        root.addView(tabs);
        root.addView(Ui.spacer(a, 10));

        if (plan) {
            LinearLayout inbox = Ui.card(a);
            root.addView(inbox);
            fillInbox(inbox);
            LinearLayout harm = Ui.card(a);
            root.addView(harm);
            loadHarmonogram(harm);
            LinearLayout sa = Ui.card(a); // 🪞 samoocena techniki (gdy trener włączył)
            root.addView(sa);
            Fx.saFillCard(a, sa, host::isCurrent);
            root.addView(Fx.mapCard(a)); // 🗺 mapa odwagi
            LinearLayout calls = Ui.card(a);
            calls.setVisibility(View.GONE);
            root.addView(calls);
            fillCalls(calls);
            CallDays.refresh(a, () -> { if (host.isCurrent()) fillCalls(calls); });
            ContactList.refresh(a, false, () -> { if (host.isCurrent()) fillCalls(calls); });
            LinearLayout where = Ui.card(a);
            where.setVisibility(View.GONE);
            root.addView(where);
            loadWhereToTrain(where);
            LinearLayout special = Ui.card(a);
            root.addView(special);
            fillSpecial(special);
            root.addView(discCard());
            root.addView(Ui.spacer(a, 20));
            TrainerInbox.markRead(a, null, null, TrainerInbox.T_CALLS, TrainerInbox.T_LIST);
            return;
        }
        LinearLayout talk = Ui.card(a); // ⏱ Ile już mówisz — minuty i słowa z serwera
        root.addView(talk);
        TalkStats.fill(a, talk, host::isCurrent);
        LinearLayout rate = Ui.card(a); // 🗣 Tempo mowy w monologach — z tekstu AI, całe nagranie
        root.addView(rate);
        SpeechRate.fill(a, rate, host::isCurrent);
        LinearLayout saCard = Ui.card(a); // 🪞 samoocena techniki — zgodność z trenerem
        root.addView(saCard);
        Fx.saFillCard(a, saCard, host::isCurrent);
        LinearLayout improve = Ui.card(a);
        improve.setVisibility(View.GONE);
        root.addView(improve);
        loadImprove(improve);
        if (sp.getBoolean("show_insp", true)) {
            LinearLayout insp = Ui.card(a);
            root.addView(insp);
            buildInspirations(insp);
        }
        LinearLayout summary = Ui.card(a);
        root.addView(summary);
        LinearLayout review = Ui.card(a);
        review.setVisibility(View.GONE);
        root.addView(review);
        LinearLayout cats = Ui.card(a);
        root.addView(cats);
        LinearLayout miles = Ui.card(a);
        root.addView(miles);
        root.addView(Ui.spacer(a, 20));

        Map<String, Integer> localCounts = new LinkedHashMap<>();
        for (Rec r : local) if (r.cat != null && !r.cat.isEmpty()) localCounts.put(r.cat, localCounts.getOrDefault(r.cat, 0) + 1);
        fillSummary(summary, local, -1);
        fillCats(cats, localCounts, null, L.t("z nagrań na tym telefonie"));
        fillMilestones(miles, localCounts, local.size());

        String q = "/harmonogram-stats/from-ns?ns_token=" + NsClient.enc(host.token()) + "&ns_email=" + NsClient.enc(host.email())
                + "&ns_server=new&date_from=1970-01-01&date_to=2999-12-31";
        NsClient.backend("GET", q, null, r -> {
            if (!host.isCurrent() || !r.ok) return;
            try {
                JSONObject dj = new JSONObject(r.body);
                if (!dj.optBoolean("ok", false)) return;
                JSONObject by = dj.optJSONObject("byCategory");
                if (by == null) return;
                Map<String, Integer> sent = new LinkedHashMap<>(), correct = new LinkedHashMap<>();
                int total = 0;
                java.util.Iterator<String> it = by.keys();
                while (it.hasNext()) {
                    JSONObject c = by.optJSONObject(it.next());
                    if (c == null) continue;
                    String nm = c.optString("category_name", "");
                    if (nm.isEmpty()) continue;
                    int s = c.optInt("sent", 0);
                    sent.put(nm, sent.getOrDefault(nm, 0) + s);
                    correct.put(nm, correct.getOrDefault(nm, 0) + c.optInt("correct", 0));
                    total += s;
                }
                fillSummary(summary, local, total);
                fillCats(cats, sent, correct, L.t("pełna historia z NewSpeech"));
                fillMilestones(miles, sent, total);
                Achievements.celebrate(a, Achievements.newlyEarned(a, sent, total)); // okienko przy nowej odznace
                JSONObject ov = dj.optJSONObject("overall");
                if (ov != null) fillReview(review, ov.optInt("reviewed", 0), ov.optInt("correct", 0));
            } catch (Exception e) { /* zostaja dane lokalne */ }
        });
    }

    // ═════════════ STATYSTYKI Z TELEFONU (wersja Play, pelna wersja bez konta) ═════════════
    private void renderLocal(List<Rec> all) {
        List<Rec> local = new ArrayList<>();
        for (Rec r : all) if (r.cat != null && !r.cat.isEmpty()) local.add(r); // tylko opisane nagrania
        java.util.Collections.sort(local, (x, y) -> Long.compare(x.time, y.time));
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Rec r : local) counts.put(r.cat, counts.getOrDefault(r.cat, 0) + 1);

        if (a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE).getBoolean("show_insp", true)) {
            LinearLayout insp = Ui.card(a);
            root.addView(insp);
            buildInspirations(insp);
        }
        LinearLayout summary = Ui.card(a);
        root.addView(summary);
        fillSummary(summary, local, -1);
        LinearLayout rate = Ui.card(a); // 🗣 tempo mowy w monologach — liczone w telefonie
        root.addView(rate);
        SpeechRate.fill(a, rate, host::isCurrent);
        LinearLayout stress = Ui.card(a);
        root.addView(stress);
        fillStress(stress, local);
        LinearLayout act = Ui.card(a);
        root.addView(act);
        fillActivity(act, local);
        LinearLayout cats = Ui.card(a);
        root.addView(cats);
        fillCats(cats, counts, null, L.t("z nagrań na tym telefonie"));
        LinearLayout special = Ui.card(a);
        root.addView(special);
        fillSpecialLocal(special);
        LinearLayout miles = Ui.card(a);
        root.addView(miles);
        fillMilestones(miles, counts, local.size());
        root.addView(Ui.spacer(a, 20));
    }

    // JAK SIE CZUJESZ — postep z gwiazdek (1 = luz … 5 = stres). Nizej = lepiej.
    private static final int[] EMO_COL = {0, 0xFF00E5A0, 0xFF88CC44, 0xFFE5D200, 0xFFFF8C00, 0xFFFF4444};

    private static int emoColor(double avg) { return EMO_COL[Math.max(1, Math.min(5, (int) Math.round(avg)))]; }

    private static String f1(double v) { return String.format(Locale.getDefault(), "%.1f", v); }

    private static double avgEmo(List<Rec> l, int from, int to) {
        double s = 0; int n = 0;
        for (int i = Math.max(0, from); i < Math.min(l.size(), to); i++) { s += l.get(i).emo; n++; }
        return n == 0 ? 0 : s / n;
    }

    private void fillStress(LinearLayout card, List<Rec> local) {
        card.removeAllViews();
        card.addView(Ui.label(a, "💚 " + L.t("JAK SIĘ CZUJESZ — POSTĘP")));
        List<Rec> st = new ArrayList<>();
        for (Rec r : local) if (r.emo >= 1 && r.emo <= 5) st.add(r);
        if (st.size() < 4) {
            card.addView(Ui.text(a, L.t("Po każdym nagraniu zaznacz gwiazdkami, jak się czułeś (1 = luz, 5 = stres). Po kilku nagraniach zobaczysz tu, jak zmienia się Twój stres."), 12f, R.color.pr_muted));
            return;
        }
        // calosc: pierwsze nagrania vs ostatnie
        int k = Math.min(10, st.size() / 2);
        double first = avgEmo(st, 0, k), last = avgEmo(st, st.size() - k, st.size());
        double diff = last - first;
        String verdict = diff <= -0.3 ? "📉 " + L.t("Stres spada — świetnie!") : diff >= 0.3 ? "📈 " + L.t("Ostatnio trudniej — to normalne, gdy wchodzisz w nowe sytuacje.") : "➡ " + L.t("Stres na podobnym poziomie.");
        LinearLayout row = Ui.row(a);
        row.addView(bigStatColor(f1(first), L.t("na początku"), emoColor(first)), Ui.weight(1f, 0));
        row.addView(bigStatColor("→", "", Ui.col(a, R.color.pr_muted)), Ui.weight(0.5f, 0));
        row.addView(bigStatColor(f1(last), L.t("ostatnio"), emoColor(last)), Ui.weight(1f, 0));
        card.addView(row);
        TextView v = Ui.text(a, verdict, 13f, R.color.pr_text);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        v.setPadding(0, (int) (8 * d), 0, (int) (4 * d));
        card.addView(v);
        TextView sc = Ui.text(a, L.f("Średnia z {0} pierwszych i {0} ostatnich nagrań · 1 = luz, 5 = stres", k), 10f, R.color.pr_muted);
        sc.setGravity(Gravity.CENTER);
        card.addView(sc);

        // per kategoria: pierwsze 3 vs ostatnie 3 (min. 4 nagrania z gwiazdkami)
        Map<String, List<Rec>> by = new LinkedHashMap<>();
        for (Rec r : st) { List<Rec> l = by.get(r.cat); if (l == null) { l = new ArrayList<>(); by.put(r.cat, l); } l.add(r); }
        List<String> easy = new ArrayList<>(), hard = new ArrayList<>();
        List<Object[]> rows = new ArrayList<>();
        for (Map.Entry<String, List<Rec>> e : by.entrySet()) {
            List<Rec> l = e.getValue();
            double lastAvg = avgEmo(l, l.size() - 3, l.size());
            if (l.size() >= 3 && lastAvg <= 2.0) easy.add(L.cat(e.getKey()));
            if (l.size() >= 3 && lastAvg >= 4.0) hard.add(L.cat(e.getKey()));
            if (l.size() < 4) continue;
            int kk = Math.min(3, l.size() / 2);
            rows.add(new Object[]{e.getKey(), avgEmo(l, 0, kk), avgEmo(l, l.size() - kk, l.size())});
        }
        java.util.Collections.sort(rows, (x, y) -> Double.compare(((double) x[2] - (double) x[1]), ((double) y[2] - (double) y[1])));
        if (!rows.isEmpty()) {
            TextView h = Ui.text(a, L.t("W kategoriach (początek → ostatnio)"), 11f, R.color.pr_muted);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setPadding(0, (int) (12 * d), 0, (int) (4 * d));
            card.addView(h);
            for (Object[] r : rows) {
                double f = (double) r[1], l = (double) r[2];
                LinearLayout cr = Ui.row(a);
                cr.setPadding(0, (int) (3 * d), 0, (int) (3 * d));
                cr.addView(Ui.text(a, L.cat((String) r[0]), 12f, R.color.pr_text), Ui.weight(1f, 6 * d));
                TextView fv = Ui.text(a, f1(f), 12f, R.color.pr_text); fv.setTextColor(emoColor(f)); cr.addView(fv);
                cr.addView(Ui.text(a, "  →  ", 12f, R.color.pr_muted));
                TextView lv = Ui.text(a, f1(l), 12f, R.color.pr_text); lv.setTextColor(emoColor(l)); lv.setTypeface(Typeface.DEFAULT_BOLD); cr.addView(lv);
                cr.addView(Ui.text(a, l <= f - 0.3 ? "  ↓" : l >= f + 0.3 ? "  ↑" : "  =", 12f, l <= f - 0.3 ? R.color.pr_accent : R.color.pr_muted));
                card.addView(cr);
            }
        }
        if (!easy.isEmpty()) {
            TextView t = Ui.text(a, "✅ " + L.t("Oswojone") + ": " + android.text.TextUtils.join(", ", easy), 12f, R.color.pr_accent);
            t.setPadding(0, (int) (10 * d), 0, 0);
            card.addView(t);
        }
        if (!hard.isEmpty()) {
            TextView t = Ui.text(a, "🎯 " + L.t("Jeszcze trudne — warto ćwiczyć") + ": " + android.text.TextUtils.join(", ", hard), 12f, R.color.pr_warn);
            t.setPadding(0, (int) (6 * d), 0, 0);
            card.addView(t);
        }
    }

    private View bigStatColor(String val, String label, int color) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        TextView v = Ui.text(a, val, 26f, R.color.pr_text);
        v.setTextColor(color);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        l.addView(v);
        if (!label.isEmpty()) {
            TextView lb = Ui.text(a, label, 10f, R.color.pr_muted);
            lb.setGravity(Gravity.CENTER);
            l.addView(lb);
        }
        return l;
    }

    // ZADANIA SPECJALNE bez trenera: odblokowane nagraniami, wykonane = nagranie z tym zadaniem
    private void fillSpecialLocal(LinearLayout card) {
        card.removeAllViews();
        List<SpecialTasks.Task> all = SpecialTasks.localOrder();
        List<SpecialTasks.Task> un = SpecialTasks.localUnlocked(a);
        Map<String, Long> doneMap = SpecialTasks.done(a);
        int doneN = 0;
        for (SpecialTasks.Task t : all) if (doneMap.containsKey(t.name)) doneN++;
        LinearLayout head = Ui.row(a);
        head.addView(Ui.label(a, "🎬 " + L.t("ZADANIA SPECJALNE")), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView cnt = Ui.text(a, L.t("wykonane") + " " + doneN + "/" + all.size(), 12f, R.color.pr_accent);
        cnt.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(cnt);
        card.addView(head);
        int left = SpecialTasks.localNextIn(a);
        TextView info = Ui.text(a, L.t("Wyzwania na kolejny poziom. Wykonaj zadanie, nagraj je w kategorii „Special” i wybierz je z listy.")
                + (left > 0 ? "\n🔒 " + L.f("Kolejne zadanie odblokujesz za {0} nagrań.", left) : ""), 11f, R.color.pr_muted);
        info.setPadding(0, (int) (2 * d), 0, (int) (8 * d));
        card.addView(info);
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("dd.MM.yyyy", Locale.getDefault());
        for (SpecialTasks.Task t : un) {
            Long at = doneMap.get(t.name);
            boolean ok = at != null;
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pd = (int) (8 * d);
            row.setPadding(pd, pd, pd, pd);
            row.setBackground(Ui.rounded(ok ? 0x2600E5A0 : 0x00000000, ok ? 0xFF00E5A0 : 0x22FFFFFF, ok ? 2 * d : d, 8 * d));
            TextView ic = Ui.text(a, t.icon, 18f, R.color.pr_text);
            ic.setGravity(Gravity.CENTER);
            ic.setBackground(Ui.rounded(t.color, 0, 0, 8 * d));
            row.addView(ic, new LinearLayout.LayoutParams((int) (34 * d), (int) (34 * d)));
            LinearLayout colL = new LinearLayout(a);
            colL.setOrientation(LinearLayout.VERTICAL);
            colL.setPadding((int) (10 * d), 0, 0, 0);
            TextView nm = Ui.text(a, t.shortNameL(), 13f, R.color.pr_text);
            if (ok) nm.setTypeface(Typeface.DEFAULT_BOLD);
            colL.addView(nm);
            colL.addView(Ui.text(a, ok ? "✓ " + L.t("wykonane") + " " + df.format(new java.util.Date(at)) : L.t("dotknij, żeby zobaczyć opis"), 10f, ok ? R.color.pr_accent : R.color.pr_muted));
            row.addView(colL, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            final String full = t.displayName();
            row.setOnClickListener(v -> new android.app.AlertDialog.Builder(a).setTitle(t.icon + " " + t.shortNameL()).setMessage(full).setPositiveButton("OK", null).show());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) (5 * d);
            card.addView(row, lp);
        }
        int locked = all.size() - un.size();
        if (locked > 0) {
            TextView lk = Ui.text(a, "🔒 " + L.f("+{0} zadań do odblokowania", locked), 12f, R.color.pr_muted);
            lk.setPadding(0, (int) (6 * d), 0, 0);
            card.addView(lk);
        }
    }

    // ═════════════ GDZIE DZIS POTRENOWAC ═════════════
    // Z pewnych danych: sytuacje zaznaczane w dzienniku jako TRUDNE (ostatnie 30 wpisow, swiezsze
    // licza sie mocniej) + kiedy ostatnio bylo nagranie w tej kategorii (NS). Propozycja = trudna
    // sytuacja, ktora dawno nie byla cwiczona; rozgrzewka = najczesciej zaznaczana jako latwa.
    private static final java.util.Map<String, String[]> TRAIN_TIPS = new java.util.HashMap<>();
    static {
        TRAIN_TIPS.put("Sklepy", new String[]{"Zapytaj sprzedawcę o skład lub pochodzenie produktu.", "Poproś o pomoc w wyborze i dopytaj o różnice między dwoma produktami."});
        TRAIN_TIPS.put("Przechodzień", new String[]{"Zapytaj przechodnia o drogę do najbliższej apteki lub przystanku.", "Zapytaj o godzinę i dodaj jedno zdanie od siebie."});
        TRAIN_TIPS.put("Telefon do miasta", new String[]{"Zadzwoń do przychodni lub urzędu i zapytaj o godziny otwarcia.", "Zadzwoń do sklepu i zapytaj, czy mają dany produkt."});
        TRAIN_TIPS.put("Telefon rodzina/znajomi", new String[]{"Zadzwoń do kogoś bliskiego i opowiedz, co dziś robiłeś.", "Umów się przez telefon na spotkanie."});
        TRAIN_TIPS.put("Restauracja Kelner", new String[]{"Zapytaj kelnera, co poleca, i zamów samodzielnie.", "Zamów kawę i dopytaj o rodzaj mleka lub deseru."});
        TRAIN_TIPS.put("Wystąpienie", new String[]{"Przygotuj 1-minutową wypowiedź i nagraj ją przed kilkoma osobami.", "Opowiedz krótko o swoim dniu na forum rodziny lub grupy."});
        TRAIN_TIPS.put("Praca / Szkoła", new String[]{"Zadaj pytanie na zajęciach lub w pracy.", "Przekaż współpracownikowi jedną informację na głos."});
        TRAIN_TIPS.put("Rodzina", new String[]{"Opowiedz przy stole jedną historię z dnia.", "Zapytaj domownika o jego plany na jutro."});
        TRAIN_TIPS.put("Przyjaciele", new String[]{"Opowiedz znajomemu o czymś, co Cię ostatnio zaciekawiło.", "Zaproponuj wspólne wyjście i ustal szczegóły."});
        TRAIN_TIPS.put("W grupie", new String[]{"Zabierz głos w grupie co najmniej raz.", "Zadaj pytanie całej grupie i poprowadź krótką rozmowę."});
    }

    private static java.util.List<String> listOf(Object v) {
        java.util.List<String> out = new ArrayList<>();
        try {
            JSONArray arr = v instanceof JSONArray ? (JSONArray) v : (v instanceof String && ((String) v).trim().startsWith("[")) ? new JSONArray((String) v) : null;
            for (int i = 0; arr != null && i < arr.length(); i++) out.add(arr.optString(i, ""));
        } catch (Exception e) { }
        return out;
    }

    private void loadWhereToTrain(LinearLayout card) {
        if (host.token() == null) return;
        String q = "/diary/from-ns?ns_token=" + NsClient.enc(host.token()) + "&ns_email=" + NsClient.enc(host.email()) + "&ns_server=new&limit=30";
        NsClient.backend("GET", q, null, r -> {
            if (!host.isCurrent() || !r.ok) return;
            final Map<String, Double> hard = new LinkedHashMap<>();
            final Map<String, Integer> hardN = new LinkedHashMap<>(), easy = new LinkedHashMap<>();
            try {
                JSONArray es = new JSONObject(r.body).optJSONArray("entries");
                long now = System.currentTimeMillis();
                for (int i = 0; es != null && i < es.length(); i++) {
                    JSONObject e = es.optJSONObject(i);
                    if (e == null) continue;
                    long t = parseDay(e.optString("entry_date", ""));
                    double days = t > 0 ? (now - t) / 86400000.0 : 30;
                    double w = days <= 7 ? 1.0 : days <= 30 ? 0.5 : 0.25;
                    for (String s : listOf(e.opt("hard_situations"))) if (!s.isEmpty()) { hard.put(s, hard.getOrDefault(s, 0.0) + w); hardN.put(s, hardN.getOrDefault(s, 0) + 1); }
                    for (String s : listOf(e.opt("easy_situations"))) if (!s.isEmpty()) easy.put(s, easy.getOrDefault(s, 0) + 1);
                }
            } catch (Exception e) { return; }
            if (hard.isEmpty()) return;
            // kiedy ostatnio nagranie w danej kategorii (NS)
            NsClient.request("GET", "/records?page_size=100&sort_by=date&sort_order=desc", host.token(), host.email(), null, null, r2 -> {
                if (!host.isCurrent()) return;
                Map<String, Long> last = new LinkedHashMap<>();
                try {
                    String b = r2.ok ? r2.body.trim() : "[]";
                    JSONArray arr = b.startsWith("[") ? new JSONArray(b) : new JSONObject(b).optJSONArray("collection");
                    for (int i = 0; arr != null && i < arr.length(); i++) {
                        JSONObject o = arr.optJSONObject(i);
                        JSONObject c = o != null ? o.optJSONObject("record_category") : null;
                        if (c == null) continue;
                        String cn = c.optString("name_pl", "").isEmpty() ? c.optString("name", "") : c.optString("name_pl", "");
                        long t = parseDay(o.optString("date", ""));
                        if (t > 0 && t > last.getOrDefault(cn, 0L)) last.put(cn, t);
                    }
                } catch (Exception e) { }
                showWhereToTrain(card, hard, hardN, easy, last);
            });
        });
    }

    private void showWhereToTrain(LinearLayout card, Map<String, Double> hard, Map<String, Integer> hardN, Map<String, Integer> easy, Map<String, Long> last) {
        long now = System.currentTimeMillis();
        List<String> order = new ArrayList<>(hard.keySet());
        // wynik = jak czesto trudna (swiezsze wazniejsze) + premia, gdy dawno nie cwiczona
        java.util.Collections.sort(order, (x, y) -> {
            double dx = last.containsKey(x) ? (now - last.get(x)) / 86400000.0 : 30, dy = last.containsKey(y) ? (now - last.get(y)) / 86400000.0 : 30;
            double sx = hard.get(x) * (1 + Math.min(dx, 30) / 10.0), sy = hard.get(y) * (1 + Math.min(dy, 30) / 10.0);
            return Double.compare(sy, sx);
        });
        card.removeAllViews();
        card.setVisibility(View.VISIBLE);
        card.addView(Ui.label(a, "🎯 " + L.t("GDZIE DZIŚ POTRENOWAĆ")));
        String top = order.get(0);
        TextView h = Ui.text(a, L.cat(top), 17f, R.color.pr_text);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setPadding(0, (int) (4 * d), 0, 0);
        card.addView(h);
        String why = L.f("W dzienniku {0}× jako trudna sytuacja", hardN.getOrDefault(top, 1));
        if (last.containsKey(top)) {
            long days = Math.max(0, (now - last.get(top)) / 86400000L);
            why += " · " + (days == 0 ? L.t("ostatnie nagranie dziś") : L.f("ostatnie nagranie {0} dni temu", days));
        } else why += " · " + L.t("jeszcze bez nagrania w tej kategorii");
        TextView w = Ui.text(a, why, 11f, R.color.pr_muted);
        card.addView(w);
        String[] tips = TRAIN_TIPS.get(top);
        if (tips != null) {
            int dayIdx = (int) ((now / 86400000L) % tips.length);
            TextView t = Ui.text(a, "💡 " + L.t(tips[dayIdx]), 13f, R.color.pr_text);
            t.setPadding(0, (int) (8 * d), 0, 0);
            card.addView(t);
        }
        // rozgrzewka z najlatwiejszej
        String warm = null; int best = 0;
        for (Map.Entry<String, Integer> e : easy.entrySet()) if (e.getValue() > best && !e.getKey().equals(top)) { best = e.getValue(); warm = e.getKey(); }
        if (warm != null) {
            TextView wu = Ui.text(a, "🔥 " + L.t("Rozgrzewka") + ": " + L.cat(warm) + " — " + L.t("sytuacja, którą zaznaczasz jako łatwą"), 11f, R.color.pr_accent);
            wu.setPadding(0, (int) (6 * d), 0, 0);
            card.addView(wu);
        }
        if (order.size() > 1) {
            StringBuilder more = new StringBuilder(L.t("Następne trudne") + ": ");
            for (int i = 1; i < Math.min(4, order.size()); i++) { if (i > 1) more.append(", "); more.append(L.cat(order.get(i))); }
            TextView m = Ui.text(a, more.toString(), 11f, R.color.pr_muted);
            m.setPadding(0, (int) (6 * d), 0, 0);
            card.addView(m);
        }
    }

    // ═════════════ ZADANIA SPECJALNE ═════════════
    // Wykonane (nagranie Special z wybranym zadaniem) sa podswietlone; najpierw zadania dla
    // systemu kursanta, reszta pod "pokaz wszystkie".
    private boolean specialAll = false;

    private boolean specialAsked = false;

    // TEST DISC — karta otwierajaca test (DiscActivity, WebView w osobnym procesie)
    private LinearLayout discCard() {
        LinearLayout card = Ui.card(a);
        LinearLayout row = Ui.row(a);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView ic = Ui.text(a, "🧭", 26f, R.color.pr_text);
        ic.setPadding(0, 0, (int) (12 * d), 0);
        row.addView(ic);
        LinearLayout tb = new LinearLayout(a);
        tb.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(a, L.t("Test DISC — Twój styl działania"), 15f, R.color.pr_text);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        tb.addView(t);
        tb.addView(Ui.text(a, L.t("48 krótkich wyborów, ok. 10 minut. Wynik zobaczy też Twój trener."), 12f, R.color.pr_muted));
        row.addView(tb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.text(a, "›", 22f, R.color.pr_muted));
        card.addView(row);
        card.setOnClickListener(v -> openDisc(a));
        return card;
    }

    public static void openDisc(android.app.Activity act) {
        android.content.SharedPreferences sp = act.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE);
        android.content.Intent i = new android.content.Intent(act, DiscActivity.class);
        i.putExtra("token", sp.getString("ns_token", ""));
        i.putExtra("email", sp.getString("ns_email", ""));
        try { act.startActivity(i); }
        catch (Exception e) { android.widget.Toast.makeText(act, L.t("Nie udało się otworzyć testu DISC — zaktualizuj aplikację."), android.widget.Toast.LENGTH_LONG).show(); }
    }

    private void fillSpecial(LinearLayout card) {
        if (!specialAsked) {
            specialAsked = true;
            SpecialTasks.refreshFromNs(a, () -> { if (host.isCurrent()) fillSpecial(card); });
        }
        card.removeAllViews();
        Map<String, Long> sentLocal = SpecialTasks.done(a);
        String mySys = a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE).getString("last_sys", "");
        int okN = 0;
        for (SpecialTasks.Task t : SpecialTasks.ALL) if ("ok".equals(SpecialTasks.state(a, t))) okN++;
        LinearLayout head = Ui.row(a);
        head.addView(Ui.label(a, "🎬 " + L.t("ZADANIA SPECJALNE")), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView cnt = Ui.text(a, L.t("zaliczone") + " " + okN + "/" + SpecialTasks.ALL.length, 12f, R.color.pr_accent);
        cnt.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(cnt);
        card.addView(head);
        TextView info = Ui.text(a, L.t("Wgraj nagranie „Special” i wybierz zadanie. Gdy trener je zaliczy, zaświeci się tu na stałe."), 11f, R.color.pr_muted);
        info.setPadding(0, (int) (2 * d), 0, (int) (8 * d));
        card.addView(info);
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("dd.MM.yyyy", Locale.getDefault());
        int hidden = 0;
        List<SpecialTasks.Task> order = new ArrayList<>();
        String[] rank = {"ok", "pending", "rejected"};
        for (String r : rank) for (SpecialTasks.Task t : SpecialTasks.ALL) if (r.equals(SpecialTasks.state(a, t))) order.add(t);
        for (SpecialTasks.Task t : SpecialTasks.ALL) if (SpecialTasks.state(a, t).isEmpty() && t.forSystem(mySys)) order.add(t);
        for (SpecialTasks.Task t : SpecialTasks.ALL) if (SpecialTasks.state(a, t).isEmpty() && !t.forSystem(mySys)) order.add(t);
        for (SpecialTasks.Task t : order) {
            String st = SpecialTasks.state(a, t);
            boolean ok = "ok".equals(st), pend = "pending".equals(st), rej = "rejected".equals(st);
            if (st.isEmpty() && !t.forSystem(mySys) && !specialAll) { hidden++; continue; }
            int col = ok ? 0xFF00E5A0 : pend ? 0xFFE8820C : rej ? 0xFFFF5050 : 0x22FFFFFF;
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pd = (int) (8 * d);
            row.setPadding(pd, pd, pd, pd);
            row.setBackground(Ui.rounded(ok ? 0x2600E5A0 : 0x00000000, col, ok ? 2 * d : d, 8 * d));
            TextView ic = Ui.text(a, t.icon, 18f, R.color.pr_text);
            ic.setGravity(Gravity.CENTER);
            ic.setBackground(Ui.rounded(t.color, 0, 0, 8 * d));
            ic.setAlpha(st.isEmpty() ? 0.6f : 1f);
            row.addView(ic, new LinearLayout.LayoutParams((int) (34 * d), (int) (34 * d)));
            LinearLayout colL = new LinearLayout(a);
            colL.setOrientation(LinearLayout.VERTICAL);
            colL.setPadding((int) (10 * d), 0, 0, 0);
            TextView nm = Ui.text(a, t.shortNameL(), 13f, st.isEmpty() ? R.color.pr_muted : R.color.pr_text);
            if (ok) nm.setTypeface(Typeface.DEFAULT_BOLD);
            colL.addView(nm);
            Long at = sentLocal.get(t.name);
            String sub = ok ? "✓ " + L.t("zaliczone przez trenera")
                    : pend ? "⏳ " + L.t("wysłane — czeka na ocenę trenera") + (at != null ? " (" + df.format(new java.util.Date(at)) + ")" : "")
                    : rej ? "↺ " + L.t("do poprawy — zobacz Korektę")
                    : (t.systems.length == 0 ? L.t("każdy system") : android.text.TextUtils.join(" · ", t.systems));
            TextView sb = Ui.text(a, sub, 10f, ok ? R.color.pr_accent : pend || rej ? R.color.pr_warn : R.color.pr_muted);
            colL.addView(sb);
            row.addView(colL, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            final String full = t.displayName();
            row.setOnClickListener(v -> new android.app.AlertDialog.Builder(a).setTitle(t.icon + " " + t.shortNameL()).setMessage(full).setPositiveButton("OK", null).show());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = (int) (5 * d);
            card.addView(row, lp);
        }
        if (hidden > 0 || specialAll) {
            TextView more = Ui.text(a, specialAll ? "▲ " + L.t("pokaż tylko dla mojego systemu") : "▼ " + L.f("pokaż wszystkie (+{0} dla innych systemów)", hidden), 12f, R.color.pr_accent);
            more.setPadding(0, (int) (6 * d), 0, (int) (2 * d));
            more.setOnClickListener(v -> { specialAll = !specialAll; fillSpecial(card); });
            card.addView(more);
        }
    }

    // ═════════════ HARMONOGRAM ═════════════
    // ═════════════ OD TRENERA: wszystko, co przyszlo od trenera, najnowsze na gorze ═════════════
    // Krotko: tylko NIEPRZECZYTANE, zgrupowane (np. "✅ 3 zaliczone · ↺ 1 do poprawy").
    // Dotkniecie grupy rozwija jej pozycje; pozycja oceny otwiera okno oceny (dane z NS — nagranie
    // nie musi byc w telefonie). Gdy wszystko przeczytane — jedna linijka + "historia".
    private String inboxOpen = "";

    private void fillInbox(LinearLayout card) {
        card.removeAllViews();
        card.addView(Ui.label(a, "📬 " + L.t("OD TRENERA")));
        List<TrainerInbox.Ev> all = TrainerInbox.all(a);
        List<TrainerInbox.Ev> rates = new ArrayList<>(), voice = new ArrayList<>(), diary = new ArrayList<>(), other = new ArrayList<>();
        int ok = 0, bad = 0;
        for (TrainerInbox.Ev e : all) {
            if (e.read) continue;
            if (TrainerInbox.T_OK.equals(e.type)) { rates.add(e); ok++; }
            else if (TrainerInbox.T_BAD.equals(e.type)) { rates.add(e); bad++; }
            else if (TrainerInbox.T_VOICE.equals(e.type)) voice.add(e);
            else if (TrainerInbox.T_DIARY.equals(e.type)) diary.add(e);
            else other.add(e);
        }
        if (rates.isEmpty() && voice.isEmpty() && diary.isEmpty() && other.isEmpty()) {
            TextView none = Ui.text(a, "✓ " + L.t("Wszystko przeczytane"), 13f, R.color.pr_accent);
            none.setTypeface(Typeface.DEFAULT_BOLD);
            card.addView(none);
            if (!all.isEmpty()) {
                boolean open = "hist".equals(inboxOpen);
                TextView h = Ui.text(a, (open ? "▴ " : "▾ ") + L.t("Historia"), 12f, R.color.pr_muted);
                h.setPadding(0, (int) (6 * d), 0, 0);
                h.setOnClickListener(v -> { inboxOpen = open ? "" : "hist"; fillInbox(card); });
                card.addView(h);
                if (open) for (int i = 0; i < Math.min(8, all.size()); i++) inboxRow(card, all.get(i));
            }
            return;
        }
        if (!rates.isEmpty()) {
            String t = (ok > 0 ? "✅ " + L.f("{0} zaliczone", ok) : "") + (ok > 0 && bad > 0 ? "  ·  " : "") + (bad > 0 ? "↺ " + L.f("{0} do poprawy", bad) : "");
            group(card, "rates", t, rates);
        }
        if (!voice.isEmpty()) group(card, "voice", "🎧 " + L.f("Komentarze głosowe: {0}", voice.size()), voice);
        for (TrainerInbox.Ev e : diary) inboxRow(card, e);
        for (TrainerInbox.Ev e : other) inboxRow(card, e);
    }

    private void group(LinearLayout card, String key, String title, List<TrainerInbox.Ev> items) {
        boolean open = key.equals(inboxOpen);
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (6 * d), (int) (9 * d), (int) (6 * d), (int) (9 * d));
        row.setBackground(Ui.rounded(0x14E53935, 0, 0, 8 * d));
        TextView t = Ui.text(a, title, 14f, R.color.pr_text);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.text(a, open ? "▴" : "▾", 16f, R.color.pr_muted));
        row.setOnClickListener(v -> { inboxOpen = open ? "" : key; fillInbox((LinearLayout) row.getParent()); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (4 * d);
        card.addView(row, lp);
        if (open) for (TrainerInbox.Ev e : items) inboxRow(card, e);
    }

    private void inboxRow(LinearLayout card, TrainerInbox.Ev e) {
        java.text.SimpleDateFormat df = new java.text.SimpleDateFormat("d.MM HH:mm", java.util.Locale.getDefault());
        LinearLayout row = Ui.row(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding((int) (14 * d), (int) (7 * d), (int) (6 * d), (int) (7 * d));
        LinearLayout tb = new LinearLayout(a);
        tb.setOrientation(LinearLayout.VERTICAL);
        TextView t = Ui.text(a, e.title, 13f, R.color.pr_text);
        if (!e.read) t.setTypeface(Typeface.DEFAULT_BOLD);
        tb.addView(t);
        tb.addView(Ui.text(a, e.sub + (e.sub.isEmpty() ? "" : "  ·  ") + df.format(new java.util.Date(e.ts)), 11f, R.color.pr_muted));
        row.addView(tb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        if (!e.rec.isEmpty() || TrainerInbox.T_DIARY.equals(e.type)) row.addView(Ui.text(a, "›", 20f, R.color.pr_muted));
        row.setOnClickListener(v -> { host.openInbox(e); if (host.isCurrent()) fillInbox(card); });
        card.addView(row);
    }

    // ═════════════ TELEFONY: dni telefonu do trenera + lista kursantów na ten okres ═════════════
    private void fillCalls(LinearLayout card) {
        card.removeAllViews();
        String today = CallDays.today();
        // tylko dzisiejsze i przyszle terminy — minione nie sa juz potrzebne
        List<CallDays.Day> ds = new ArrayList<>();
        for (CallDays.Day dd : CallDays.days(a)) if (dd.day.compareTo(today) >= 0) ds.add(dd);
        List<ContactList.Member> ms = ContactList.members(a);
        if (ds.isEmpty() && ms.isEmpty()) { card.setVisibility(View.GONE); return; }
        card.setVisibility(View.VISIBLE);
        card.addView(Ui.label(a, "📞 " + L.t("TELEFONY W HARMONOGRAMIE")));
        if (!ds.isEmpty()) {
            TextView h = Ui.text(a, L.t("Zadzwoń do trenera:"), 13f, R.color.pr_text);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            h.setPadding(0, (int) (4 * d), 0, (int) (2 * d));
            card.addView(h);
            java.text.SimpleDateFormat in = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            java.text.SimpleDateFormat wd = new java.text.SimpleDateFormat("EEE", new java.util.Locale(L.lang()));
            for (CallDays.Day dd : ds) {
                boolean past = dd.day.compareTo(today) < 0, isToday = dd.day.equals(today);
                LinearLayout row = Ui.row(a);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                row.setPadding((int) (8 * d), (int) (6 * d), (int) (8 * d), (int) (6 * d));
                if (isToday) row.setBackground(Ui.rounded(0x3300E676, 0xFF00E676, d, 8 * d));
                String w = "";
                try { w = wd.format(in.parse(dd.day)) + " "; } catch (Exception e) { }
                LinearLayout tb = new LinearLayout(a);
                tb.setOrientation(LinearLayout.VERTICAL);
                TextView t1 = Ui.text(a, (past ? "✓ " : isToday ? "👉 " : "📅 ") + w + dd.label() + (isToday ? "  · " + L.t("dziś") : ""), 14f, past ? R.color.pr_muted : R.color.pr_text);
                t1.setTypeface(Typeface.DEFAULT_BOLD);
                if (isToday) t1.setTextColor(0xFF00E676);
                tb.addView(t1);
                String sub = (dd.trainer.isEmpty() ? "" : dd.trainer) + (dd.note.isEmpty() ? "" : (dd.trainer.isEmpty() ? "" : " · ") + dd.note);
                if (!sub.isEmpty()) tb.addView(Ui.text(a, sub, 11f, R.color.pr_muted));
                row.addView(tb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                if (!past && !dd.phone.isEmpty()) {
                    android.widget.Button call = Ui.button(a, "☎", R.color.pr_accent, true);
                    call.setOnClickListener(v -> CallRecUi.dial(a, dd.phone, dd.trainer));
                    row.addView(call, new LinearLayout.LayoutParams((int) (56 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
                }
                card.addView(row);
            }
        }
        if (!ms.isEmpty()) {
            java.util.Set<String> called = ContactList.calledInPeriod(a);
            int goal = ContactList.goal(a), done = 0;
            for (ContactList.Member cm : ms) if (called.contains(cm.label)) done++;
            String to = ContactList.periodTo(a);
            TextView p = Ui.text(a, (done >= goal ? "🎉 " : "👥 ") + L.f("Rozmowy z kursantami z listy: {0}/{1}", Math.min(done, goal), goal)
                    + (to.length() >= 10 ? "  ·  " + L.f("do {0}", to.substring(8, 10) + "." + to.substring(5, 7)) : ""), 13f, R.color.pr_text);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            if (done >= goal) p.setTextColor(0xFF00E676);
            p.setPadding(0, (int) (10 * d), 0, (int) (2 * d));
            card.addView(p);
            android.widget.ProgressBar pb = new android.widget.ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            pb.setMax(goal);
            pb.setProgress(Math.min(done, goal));
            card.addView(pb);
            // LISTA KURSANTOW DO ZADZWONIENIA — zwijana, z przyciskiem ☎ (bez czekania na nagranie)
            android.content.SharedPreferences sp = a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE);
            boolean open = sp.getBoolean("calls_list_open", true);
            String ln = ContactList.listName(a);
            TextView head = Ui.text(a, (open ? "▾ " : "▸ ") + "📋 " + L.f("Do kogo dzwonić ({0})", ms.size()) + (ln.isEmpty() ? "" : " · " + ln), 13f, R.color.pr_text);
            head.setTypeface(Typeface.DEFAULT_BOLD);
            head.setPadding(0, (int) (10 * d), 0, (int) (6 * d));
            head.setOnClickListener(v -> { sp.edit().putBoolean("calls_list_open", !open).apply(); fillCalls(card); });
            card.addView(head);
            if (open) {
                List<ContactList.Member> sorted = new ArrayList<>(ms);
                java.util.Collections.sort(sorted, (x, y) -> Boolean.compare(called.contains(x.label), called.contains(y.label)));
                for (ContactList.Member cm : sorted) {
                    String sn = cm.label;
                    boolean was = called.contains(sn);
                    LinearLayout row = Ui.row(a);
                    row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                    int pd = (int) (10 * d);
                    row.setPadding(pd, pd, pd, pd);
                    row.setBackground(Ui.rounded(0xFF1E2430, 0x44FFFFFF, d, 10 * d));
                    row.setAlpha(was ? 0.7f : 1f);
                    LinearLayout tb = new LinearLayout(a);
                    tb.setOrientation(LinearLayout.VERTICAL);
                    TextView nm = Ui.text(a, sn + (was ? "   ✔ " + L.t("rozmowa była") : ""), 16f, R.color.pr_text);
                    nm.setTextColor(0xFF00E676);
                    nm.setTypeface(Typeface.DEFAULT_BOLD);
                    tb.addView(nm);
                    TextView ph = Ui.text(a, cm.phone, 15f, R.color.pr_text);
                    ph.setTextColor(0xFFFFFFFF);
                    ph.setTypeface(Typeface.DEFAULT_BOLD);
                    tb.addView(ph);
                    if (!cm.note.isEmpty()) { TextView nt = Ui.text(a, cm.note, 11f, R.color.pr_text); nt.setTextColor(0xFFB0B8C4); tb.addView(nt); }
                    row.addView(tb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    android.widget.Button call = Ui.button(a, "☎", R.color.pr_accent, true);
                    call.setOnClickListener(v -> CallRecUi.dial(a, cm.phone, sn));
                    row.addView(call, new LinearLayout.LayoutParams((int) (60 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    rlp.bottomMargin = (int) (6 * d);
                    card.addView(row, rlp);
                }
            }
            card.addView(Ui.text(a, CallRecService.enabled(a) && CallRecService.autoOn(a)
                    ? L.t("Dzwoń przyciskiem ☎ — rozmowa nagra się sama, a po rozłączeniu zapiszesz ją z wybraną osobą.")
                    : L.t("Po rozmowie nagraj ją w kategorii „Phone do Kursanta/Trenera” i wybierz osobę — licznik sam się uzupełni."), 11f, R.color.pr_muted));
        }
        CallRecUi.addArmRow(a, card, () -> fillCalls(card));
    }

    // HARMONOGRAM W PAMIECI: przy zmianie okna pokazujemy od razu ostatnio pobrany harmonogram
    // (bez "Wczytywanie…"); z serwera odswiezamy dopiero, gdy ma ponad 10 min, po wyslaniu
    // nagrania albo po dotknieciu ⟳.
    private static final long HARMO_TTL = 10 * 60 * 1000L;

    public static void invalidateHarmonogram(android.content.Context c) {
        c.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE).edit().putLong("harmo_cache_at", 0L).apply();
    }

    private boolean harmoFresh = false;
    private void loadHarmonogram(LinearLayout card) { loadHarmonogram(card, false); }

    private void loadHarmonogram(LinearLayout card, boolean force) {
        android.content.SharedPreferences sp = a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE);
        String cached = sp.getString("harmo_cache", null);
        harmoFresh = force || sp.getLong("harmo_cache_at", 0L) == 0L; // po nowym nagraniu / ⟳ — serwer liczy od razu
        boolean shown = false;
        if (cached != null) {
            try {
                JSONObject cj = new JSONObject(cached);
                if (host.email().equals(cj.optString("email", "")) && cj.optJSONObject("visit") != null) {
                    fillHarmonogram(card, cj.optJSONObject("visit"), cj.optJSONObject("by"), cj.optString("from", ""), cj.optString("to", ""));
                    shown = true;
                }
            } catch (Exception e) { }
        }
        if (shown && !force && System.currentTimeMillis() - sp.getLong("harmo_cache_at", 0L) < HARMO_TTL) return;
        if (shown) { setHarmoRefreshing(card, true); fetchHarmonogram(card, null); return; }
        card.removeAllViews();
        card.addView(Ui.label(a, "📅 " + L.t("HARMONOGRAM")));
        TextView loading = Ui.text(a, "⏳ " + L.t("Wczytywanie harmonogramu…"), 12f, R.color.pr_muted);
        card.addView(loading);
        fetchHarmonogram(card, loading);
    }

    // Ikonka ⟳ w naglowku karty — kreci sie podczas odswiezania
    private void setHarmoRefreshing(LinearLayout card, boolean on) {
        View v = card.findViewWithTag("harmo_refresh");
        if (v instanceof TextView) ((TextView) v).setText(on ? "⏳" : "⟳");
    }

    private void fetchHarmonogram(LinearLayout card, TextView loading) {
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        NsClient.request("GET", "/visit_dates?page=1&page_size=50&sort_by=date&sort_order=asc&date_from=" + today, host.token(), host.email(), null, null, r1 -> {
            JSONObject next = firstWithReqs(r1);
            if (next != null) { loadPrev(card, next); return; }
            NsClient.request("GET", "/visit_dates?page=1&page_size=50&sort_by=date&sort_order=desc", host.token(), host.email(), null, null, r2 -> {
                JSONObject last = firstWithReqs(r2);
                if (last == null) {
                    if (loading != null) loading.setText(r1.ok ? L.t("Brak harmonogramu — trener nie ustalił jeszcze wymagań.") : L.t("Nie udało się wczytać harmonogramu."));
                    else setHarmoRefreshing(card, false);
                    if (r1.ok) a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE).edit().remove("harmo_cache").apply();
                    return;
                }
                loadPrev(card, last);
            });
        });
    }

    private static JSONArray coll(NsClient.Result r) {
        if (!r.ok) return null;
        try {
            String b = r.body.trim();
            if (b.startsWith("[")) return new JSONArray(b);
            return new JSONObject(b).optJSONArray("collection");
        } catch (Exception e) { return null; }
    }

    private static JSONObject firstWithReqs(NsClient.Result r) {
        JSONArray arr = coll(r);
        if (arr == null) return null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject v = arr.optJSONObject(i);
            if (v == null) continue;
            JSONArray reqs = v.optJSONArray("visit_record_requirements");
            if (reqs != null && reqs.length() > 0) return v;
        }
        return null;
    }

    private void loadPrev(LinearLayout card, JSONObject visit) {
        String vDate = visit.optString("date", "");
        String vId = visit.optString("id", "");
        NsClient.request("GET", "/visit_dates?page=1&page_size=50&sort_by=date&sort_order=desc", host.token(), host.email(), null, null, r -> {
            String start = null;
            JSONArray arr = coll(r);
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject v = arr.optJSONObject(i);
                    if (v == null || vId.equals(v.optString("id", ""))) continue;
                    String dd = v.optString("date", "");
                    JSONArray pq = v.optJSONArray("visit_record_requirements");
                if (pq == null || pq.length() == 0) continue; // poprzedni HARMONOGRAM = poprzedni termin z wymaganiami (zwykły dzień spotkania bez wymagań nie ucina okresu — inaczej liczby spadały do zera)
                if (!dd.isEmpty() && dd.compareTo(vDate) < 0) { start = HarmoGoal.dayAfter(dd); break; } // nagrania z dnia poprzedniego harmonogramu naleza do starego okresu
                }
            }
            if (start == null) start = visit.optString("created_at", "1970-01-01");
            String from = start.length() >= 10 ? start.substring(0, 10) : start;
            String to = vDate.length() >= 10 ? vDate.substring(0, 10) : vDate;
            String q = "/harmonogram-stats/from-ns?ns_token=" + NsClient.enc(host.token()) + "&ns_email=" + NsClient.enc(host.email())
                    + "&ns_server=new&date_from=" + from + "&date_to=" + to + (harmoFresh ? "&fresh=1" : "");
            HarmoGoal.statsFor(host.token(), host.email(), vId, q, rs -> {
                if (!host.isCurrent()) return;
                JSONObject by = null;
                try { JSONObject dj = new JSONObject(rs.body); if (dj.optBoolean("ok", false)) by = dj.optJSONObject("byCategory"); } catch (Exception e) { }
                if (by == null && card.findViewWithTag("harmo_refresh") == null) {
                    // pierwsze wczytanie bez liczb z serwera — pokazujemy błąd zamiast samych zer
                    card.removeAllViews();
                    card.addView(Ui.label(a, "📅 " + L.t("HARMONOGRAM")));
                    TextView er = Ui.text(a, "⚠ " + L.t("Nie udało się pobrać liczb harmonogramu") + (rs.status > 0 ? " (" + rs.status + ")" : "") + ". " + L.t("Dotknij, aby spróbować ponownie."), 12f, R.color.pr_muted);
                    er.setOnClickListener(v -> loadHarmonogram(card, true));
                    card.addView(er);
                    return;
                }
                if (by == null && card.findViewWithTag("harmo_refresh") != null) {
                    // brak polaczenia — zostaje harmonogram z pamieci (nie zerujemy liczb)
                    setHarmoRefreshing(card, false);
                    android.widget.Toast.makeText(a, L.t("Nie udało się odświeżyć harmonogramu — sprawdź internet."), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                if (by != null) {
                    try {
                        JSONObject cj = new JSONObject().put("email", host.email()).put("visit", visit).put("by", by).put("from", from).put("to", to);
                        a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE).edit()
                                .putString("harmo_cache", cj.toString()).putLong("harmo_cache_at", System.currentTimeMillis()).apply();
                    } catch (Exception e) { }
                }
                fillHarmonogram(card, visit, by, from, to);
            });
        });
    }

    private static int miss(Object[] rw) {
        int need = (Integer) rw[1], correct = (Integer) rw[3];
        return Math.max(0, need - Math.min(correct, need));
    }

    private void fillHarmonogram(LinearLayout card, JSONObject visit, JSONObject by, String from, String to) {
        card.removeAllViews();
        // naglowek: HARMONOGRAM + kiedy pobrano + ⟳ odswiez
        LinearLayout hh = Ui.row(a);
        hh.setGravity(android.view.Gravity.CENTER_VERTICAL);
        hh.addView(Ui.label(a, "📅 " + L.t("HARMONOGRAM")), new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        long at = a.getSharedPreferences("app_settings", android.content.Context.MODE_PRIVATE).getLong("harmo_cache_at", 0L);
        if (at > 0) {
            String ago = new java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(new java.util.Date(at));
            hh.addView(Ui.text(a, L.f("stan z {0}", ago), 10f, R.color.pr_muted));
        }
        TextView rf = Ui.text(a, "⟳", 22f, R.color.pr_accent);
        rf.setTag("harmo_refresh");
        rf.setPadding((int) (12 * d), 0, (int) (4 * d), 0);
        rf.setOnClickListener(v -> { setHarmoRefreshing(card, true); loadHarmonogram(card, true); });
        hh.addView(rf);
        card.addView(hh);
        long deadline = parseDay(to);
        long now = System.currentTimeMillis();
        boolean active = deadline + 86400000L > now;
        int daysLeft = (int) Math.max(0, Math.ceil((deadline + 86400000L - now) / 86400000.0));
        String dl = to.length() >= 10 ? to.substring(8, 10) + "." + to.substring(5, 7) + "." + to.substring(0, 4) : to;

        JSONArray reqs = HarmoGoal.mergeReqs(visit.optJSONArray("visit_record_requirements"));
        int totReq = 0, totCorrect = 0, totSent = 0;
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; reqs != null && i < reqs.length(); i++) {
            JSONObject rq = reqs.optJSONObject(i);
            if (rq == null) continue;
            JSONObject cat = rq.optJSONObject("record_category");
            String cid = cat != null ? cat.optString("id", "") : "";
            String cname = cat != null ? (cat.optString("name_pl", "").isEmpty() ? cat.optString("name", "") : cat.optString("name_pl", "")) : "?";
            int need = rq.optInt("records_count", 0);
            int sent = 0, correct = 0, reviewed = 0;
            if (by != null && by.optJSONObject(cid) != null) {
                JSONObject b = by.optJSONObject(cid);
                sent = b.optInt("sent", 0); correct = b.optInt("correct", 0); reviewed = b.optInt("reviewed", correct);
            }
            totReq += need; totCorrect += Math.min(correct, need); totSent += sent;
            rows.add(new Object[]{cname, need, sent, correct, Math.max(correct, reviewed)});
        }
        int missing = Math.max(0, totReq - totCorrect);
        int pct = totReq > 0 ? Math.min(100, Math.round(totCorrect * 100f / totReq)) : 0;

        // Duzy, czytelny naglowek: procent + ile brakuje + do kiedy
        LinearLayout hero = Ui.row(a);
        hero.setPadding(0, (int) (4 * d), 0, (int) (10 * d));
        TextView big = Ui.text(a, pct + "%", 40f, R.color.pr_accent);
        big.setTypeface(Typeface.DEFAULT_BOLD);
        hero.addView(big, new LinearLayout.LayoutParams((int) (110 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout heroTxt = new LinearLayout(a);
        heroTxt.setOrientation(LinearLayout.VERTICAL);
        TextView h1 = Ui.text(a, missing == 0 ? "🎉 " + L.t("Harmonogram wykonany!") : L.f("Brakuje {0} zaliczonych nagrań", missing), 15f, R.color.pr_text);
        h1.setTypeface(Typeface.DEFAULT_BOLD);
        heroTxt.addView(h1);
        heroTxt.addView(Ui.text(a, active ? L.f("Harmonogram do {0} — zostało {1} dni", dl, daysLeft) : L.f("Harmonogram zakończył się {0}", dl), 12f, active && daysLeft <= 3 && missing > 0 ? R.color.pr_warn : R.color.pr_muted));
        heroTxt.addView(Ui.text(a, active ? "⏳ " + L.f("Po {0} tylko 3 nowe nagrania dziennie", dl) : "⏳ " + L.t("Teraz tylko 3 nowe nagrania dziennie"), 11f, active ? R.color.pr_pause : R.color.pr_warn));
        heroTxt.addView(Ui.text(a, L.f("zaliczone {0} z {1} · wysłane {2}", totCorrect, totReq, totSent), 11f, R.color.pr_muted));
        hero.addView(heroTxt, Ui.weight(1f, 0));
        card.addView(hero);
        card.addView(bar(pct / 100f, pct >= 100 ? 0xFF00C853 : 0xFFE8820C, 10));
        if (!active && !BuildConfig.PLAY) { // harmonogram sie skonczyl — mozna zamowic kolejna analize mowy (nie w Google Play: zasady platnosci)
            card.addView(Ui.spacer(a, 10));
            card.addView(AnalysisOffer.card(a, true));
        }

        // Tempo + motywacja
        if (totReq > 0 && active && missing > 0) {
            long start = parseDay(from);
            int elapsed = (int) Math.max(1, Math.ceil((now - start) / 86400000.0));
            int remainingToSend = Math.max(0, totReq - totSent);
            double needed = daysLeft > 0 ? Math.max(missing, remainingToSend) / (double) daysLeft : missing;
            double actual = totSent / (double) elapsed;
            boolean onTrack = actual >= needed - 0.01;
            card.addView(tip(onTrack ? "⚡ " + L.f("Świetnie! W tym tempie zdążysz przed terminem ({0} dni zostało).", daysLeft)
                    : "⚡ " + L.f("Aby zdążyć, potrzebujesz ok. {0} nagrań dziennie.", (int) Math.ceil(needed)), onTrack ? R.color.pr_accent : R.color.pr_warn));
        }
        card.addView(tip(motivation(), R.color.pr_accent));

        // Pomysl na nagranie: kategoria z najwiekszym brakiem
        Object[] worst = null;
        for (Object[] rw : rows) if (miss(rw) > 0 && (worst == null || miss(rw) > miss(worst))) worst = rw;
        if (worst != null) {
            String[] ideas = {"Nagraj w kategorii {0} — brakuje jeszcze {1} zaliczonych.", "Kategoria {0} czeka — jeszcze {1} nagrań i będzie zaliczona!", "Mała sesja w kategorii {0}? Potrzebujesz {1} zaliczonych."};
            card.addView(tip("💡 " + L.f(ideas[Calendar.getInstance().get(Calendar.DAY_OF_MONTH) % ideas.length], L.cat((String) worst[0]), miss(worst)), R.color.pr_pause));
        }

        // Per kategoria: co i ile brakuje (najwieksze braki na gorze)
        TextView sub = Ui.label(a, L.t("CO JESZCZE TRZEBA NAGRAĆ"));
        sub.setPadding(0, (int) (12 * d), 0, (int) (6 * d));
        card.addView(sub);
        java.util.Collections.sort(rows, (x, y) -> Integer.compare(miss(y), miss(x)));
        for (Object[] rw : rows) {
            int need = (Integer) rw[1], sent = (Integer) rw[2], correct = (Integer) rw[3];
            int m = miss(rw);
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, (int) (4 * d), 0, (int) (6 * d));
            LinearLayout top = Ui.row(a);
            int reviewedN = (Integer) rw[4];
            TextView nm = Ui.text(a, (m == 0 ? "✅ " : "") + L.cat((String) rw[0]) + "  ▾", 13f, R.color.pr_text);
            nm.setTypeface(Typeface.DEFAULT_BOLD);
            top.addView(nm, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(Ui.text(a, m == 0 ? L.t("zaliczone") : L.f("brakuje {0}", m), 12f, m == 0 ? R.color.pr_accent : R.color.pr_warn));
            row.addView(top);
            row.addView(bar(need > 0 ? Math.min(1f, correct / (float) need) : 0f, m == 0 ? 0xFF00C853 : 0xFFE8820C, 7));
            String detail = L.f("✓ {0} z {1}", Math.min(correct, need), need) + (sent > correct ? " · " + L.f("{0} czeka na ocenę / do poprawy", sent - correct) : "");
            row.addView(Ui.text(a, detail, 10f, R.color.pr_muted));
            // Po kliknieciu: rozwiniecie — ile nagral, ile OK, ile do korekty, ile czeka
            LinearLayout more = new LinearLayout(a);
            more.setOrientation(LinearLayout.VERTICAL);
            more.setVisibility(View.GONE);
            more.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
            more.setBackground(Ui.rounded(Ui.col(a, R.color.pr_bg), Ui.col(a, R.color.pr_border), d, 10 * d));
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = (int) (6 * d);
            int toFix = Math.max(0, reviewedN - correct), waiting = Math.max(0, sent - reviewedN);
            LinearLayout grid = Ui.row(a);
            grid.addView(bigStat(String.valueOf(sent), L.t("nagrane / wysłane"), R.color.pr_purple), Ui.weight(1f, 0));
            grid.addView(bigStat(String.valueOf(correct), L.t("zaliczone ✓"), R.color.pr_accent), Ui.weight(1f, 0));
            grid.addView(bigStat(String.valueOf(toFix), L.t("do korekty"), R.color.pr_warn), Ui.weight(1f, 0));
            grid.addView(bigStat(String.valueOf(waiting), L.t("czeka na ocenę"), R.color.pr_pause), Ui.weight(1f, 0));
            more.addView(grid);
            TextView req = Ui.text(a, L.f("Wymagane w harmonogramie: {0} zaliczonych", need) + (m > 0 ? " · " + L.f("brakuje {0}", m) : " · ✓"), 11f, R.color.pr_muted);
            req.setGravity(Gravity.CENTER);
            req.setPadding(0, (int) (6 * d), 0, 0);
            more.addView(req);
            if (toFix > 0) {
                TextView tip = Ui.text(a, "🔄 " + L.t("Nagrania do korekty znajdziesz w zakładce KOREKTA — poprawki nie mają limitu."), 11f, R.color.pr_warn);
                tip.setPadding(0, (int) (4 * d), 0, 0);
                more.addView(tip);
            }
            row.addView(more, mlp);
            row.setOnClickListener(v -> {
                boolean open = more.getVisibility() != View.VISIBLE;
                more.setVisibility(open ? View.VISIBLE : View.GONE);
                nm.setText((m == 0 ? "✅ " : "") + L.cat((String) rw[0]) + (open ? "  ▴" : "  ▾"));
            });
            card.addView(row);
        }
    }

    // Pora dnia + dzisiejsze nagrania -> komunikat motywacyjny (jak w PitchRec)
    private String motivation() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        int n = todayCount;
        int pick = Calendar.getInstance().get(Calendar.DAY_OF_MONTH) % 2;
        String[] m;
        if (h < 10) m = n > 0 ? new String[]{"Dobry początek dnia! Już {0} nagrań za Tobą 💪", "Świetnie, że zaczynasz dzień od nagrań!"} : new String[]{"Dzień dobry! Dobry moment na pierwsze nagranie dnia.", "Rano głos jest najczystszy — to dobry czas na nagrania."};
        else if (h < 14) m = n > 0 ? new String[]{"Już {0} nagrań dzisiaj — tak dalej!", "Dobre tempo jak na środek dnia 👍"} : new String[]{"Połowa dnia — może czas na chwilę nagrań?", "Krótka przerwa na nagranie dobrze zrobi."};
        else if (h < 19) m = n > 0 ? new String[]{"Popołudniowy postęp: {0} nagrań 🎯", "Niezły wynik na dziś, jeszcze chwila i będzie więcej."} : new String[]{"Popołudnie to dobry czas na nagranie przed wieczorem.", "Jeszcze nic dzisiaj? Mała sesja teraz się przyda."};
        else m = n > 0 ? new String[]{"Dzisiaj zrobione: {0} nagrań — gratulacje!", "Dobry dzień za Tobą, {0} nagrań w skrzynce."} : new String[]{"Wieczór to ostatnia szansa na dzisiejsze nagranie.", "Jeszcze jedno nagranie przed snem?"};
        return "✨ " + L.f(m[pick], n);
    }

    private View tip(String text, int colorRes) {
        TextView t = Ui.text(a, text, 12f, R.color.pr_text);
        int c = Ui.col(a, colorRes);
        t.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
        t.setBackground(Ui.rounded((c & 0x00FFFFFF) | 0x18000000, (c & 0x00FFFFFF) | 0x66000000, d, 10 * d));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (8 * d);
        t.setLayoutParams(lp);
        return t;
    }

    private View bar(float frac, int color, int hDp) {
        LinearLayout track = new LinearLayout(a);
        track.setBackground(Ui.rounded(Ui.col(a, R.color.pr_border), 0, 0, hDp / 2f * d));
        float w = Math.max(frac > 0 ? 0.03f : 0f, Math.min(1f, frac));
        View fill = new View(a);
        fill.setBackground(Ui.rounded(color, 0, 0, hDp / 2f * d));
        track.addView(fill, new LinearLayout.LayoutParams(0, (int) (hDp * d), w));
        track.addView(new View(a), new LinearLayout.LayoutParams(0, (int) (hDp * d), 1f - w + 0.0001f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (3 * d);
        lp.bottomMargin = (int) (3 * d);
        track.setLayoutParams(lp);
        return track;
    }

    // ═════════════ CO POPRAWIC (ostatnia ocena trenera) ═════════════
    private void loadImprove(LinearLayout card) {
        NsClient.request("GET", "/records?page_size=10&sort_by=date&sort_order=desc", host.token(), host.email(), null, null, r -> {
            if (!host.isCurrent()) return;
            JSONArray arr = coll(r);
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject rec = arr.optJSONObject(i);
                if (rec == null || rec.isNull("reviewed_at")) continue;
                JSONArray rates = rec.optJSONArray("record_rates");
                if (rates == null || rates.length() == 0) continue;
                List<String[]> bad = new ArrayList<>();
                for (int j = 0; j < rates.length(); j++) {
                    JSONObject rt = rates.optJSONObject(j);
                    if (rt == null) continue;
                    JSONObject unit = rt.optJSONObject("record_rate_unit");
                    JSONObject cat = rt.optJSONObject("record_rate_category");
                    if (unit == null || unit.optInt("percent_mark", 100) >= 100) continue;
                    bad.add(new String[]{loc(cat), loc(unit), String.valueOf(unit.optInt("percent_mark", 0))});
                }
                if (bad.isEmpty()) return;
                card.setVisibility(View.VISIBLE);
                card.addView(Ui.label(a, "🎯 " + L.t("CO POPRAWIĆ W NASTĘPNYM NAGRANIU")));
                card.addView(Ui.text(a, L.t("Z ostatniej oceny trenera:"), 11f, R.color.pr_muted));
                for (String[] b : bad) {
                    int pct = Integer.parseInt(b[2]);
                    TextView t = Ui.text(a, "● " + b[0] + " — " + b[1], 13f, R.color.pr_text);
                    t.setTextColor(pct < 50 ? 0xFFFF5050 : 0xFFE8820C);
                    t.setPadding(0, (int) (4 * d), 0, 0);
                    card.addView(t);
                }
                return;
            }
        });
    }

    private String loc(JSONObject o) {
        if (o == null) return "";
        RateNames.learn(a, o);
        String l = L.lang();
        String v = "cs".equals(l) || "sk".equals(l) ? o.optString("name_cz", "") : "pl".equals(l) ? o.optString("name_pl", "") : "en".equals(l) ? o.optString("name_en", "") : "";
        if (!v.isEmpty() && !"null".equals(v)) return v;
        String pl = o.optString("name_pl", "");
        if (pl.isEmpty() || "null".equals(pl)) pl = o.optString("name", "");
        return RateNames.tr("null".equals(pl) ? "" : pl);
    }

    // ═════════════ INSPIRACJE NA DZIS ═════════════
    private void buildInspirations(LinearLayout card) {
        card.addView(Ui.label(a, "💡 " + L.t("INSPIRACJE NA DZIŚ")));
        TextView info = Ui.text(a, L.t("Miejsca w pobliżu i pomysły, co nagrać."), 12f, R.color.pr_muted);
        card.addView(info);
        Button go = Ui.button(a, "📍 " + L.t("Pokaż miejsca w pobliżu"), R.color.pr_accent, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = (int) (8 * d);
        card.addView(go, lp);
        go.setOnClickListener(v -> {
            go.setVisibility(View.GONE);
            info.setText("⏳ " + L.t("Pobieranie GPS…"));
            if (!GpsHelper.hasPermission(a)) { MainActivity.requestLocationPermission(a); info.setText("📍 " + L.t("Włącz lokalizację i spróbuj ponownie.")); go.setVisibility(View.VISIBLE); return; }
            GpsHelper.requestFix(a, loc -> {
                android.location.Location l = loc != null ? loc : GpsHelper.lastFix;
                if (l == null) { info.setText("📍 " + L.t("GPS niedostępny. Włącz lokalizację i spróbuj ponownie.")); go.setVisibility(View.VISIBLE); return; }
                info.setText("⏳ " + L.t("Szukam miejsc w pobliżu…"));
                fetchPlaces(card, info, l.getLatitude(), l.getLongitude());
            });
        });
    }

    // Miejsca w poblizu — jak fetchNearbyPlaces w PWA: Overpass + Nominatim (przez proxy)
    // ROWNOLEGLE, promien 5 km, wyniki scalone; wystarczy, ze jedno zrodlo odpowie.
    // Pamiec podreczna 30 min, zeby nie meczyc serwera przy kazdym wejsciu.
    private static List<Object[]> placesCache;
    private static String placesCacheKey;
    private static long placesCacheAt;

    private void fetchPlaces(LinearLayout card, TextView info, double lat, double lon) {
        String key = Math.round(lat * 100) + "," + Math.round(lon * 100);
        if (placesCache != null && key.equals(placesCacheKey) && System.currentTimeMillis() - placesCacheAt < 30 * 60 * 1000L) {
            info.setText("📍 " + L.f("MIEJSCA W POBLIŻU ({0})", placesCache.size()));
            showPlaces(card, placesCache, 0);
            return;
        }
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        new Thread(() -> {
            final String[] err = {null};
            // 1) Overpass: proxy, a gdy nie odpowie (521/504 — przeciazony serwer map) kolejne
            //    publiczne serwery Overpass bezposrednio. 2) Nominatim tylko awaryjnie.
            List<Object[]> raw = overpass(lat, lon, err);
            if (raw.isEmpty()) raw = nominatimFallback(lat, lon, err);
            List<Object[]> all = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            String[] skip = {"parking", "toilets", "bench", "waste_basket", "bicycle_parking", "atm", "charging_station", "vending_machine", "recycling"};
            for (Object[] p : raw) {
                String nm = ((String) p[0]).trim();
                if (nm.isEmpty() || !seen.add(nm.toLowerCase(Locale.ROOT))) continue;
                boolean sk = false;
                for (String s2 : skip) if (s2.equals(p[2])) sk = true;
                if (sk || (Integer) p[1] > 5000) continue;
                all.add(p);
            }
            java.util.Collections.sort(all, (x, y) -> (Integer) x[1] - (Integer) y[1]);
            main.post(() -> {
                if (!host.isCurrent()) return;
                if (all.isEmpty()) {
                    if (err[0] == null) { info.setText(L.t("Nie znaleziono miejsc w pobliżu.")); return; }
                    info.setText(L.t("Serwery map są teraz przeciążone — to nie wina Twojego internetu. Spróbuj za chwilę.") + " (" + err[0] + ")");
                    Button again = Ui.button(a, "↻ " + L.t("Spróbuj ponownie"), R.color.pr_accent, false);
                    again.setOnClickListener(v -> { card.removeView(again); info.setText("⏳ " + L.t("Szukam miejsc w pobliżu…")); fetchPlaces(card, info, lat, lon); });
                    card.addView(again);
                    return;
                }
                placesCache = all; placesCacheKey = key; placesCacheAt = System.currentTimeMillis();
                info.setText("📍 " + L.f("MIEJSCA W POBLIŻU ({0})", all.size()));
                showPlaces(card, all, 0);
            });
        }).start();
    }

    private static int dist(double lat, double lon, double la, double lo) {
        double dLat = (la - lat) * 111000, dLon = (lo - lon) * 111000 * Math.cos(Math.toRadians(lat));
        return (int) Math.round(Math.sqrt(dLat * dLat + dLon * dLon));
    }

    private static String http(String method, String url, String form) throws Exception { return http(method, url, form, 25000); }

    private static String http(String method, String url, String form, int readMs) throws Exception {
        java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(8000);
        c.setReadTimeout(readMs);
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "NewSpeechMp3Rec/1.0 (Android; newspeech)");
        if (form != null) {
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            try (java.io.OutputStream os = c.getOutputStream()) { os.write(form.getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
        }
        int st = c.getResponseCode();
        java.io.InputStream in = st >= 400 ? c.getErrorStream() : c.getInputStream();
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        if (in != null) { byte[] b = new byte[8192]; int n; while ((n = in.read(b)) > 0) bo.write(b, 0, n); in.close(); }
        c.disconnect();
        if (st < 200 || st >= 300) throw new java.io.IOException("HTTP " + st);
        return new String(bo.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    // Serwery Overpass po kolei: najpierw nasz proxy, potem publiczne kopie (apka nie ma
    // ograniczen CORS). Blad 521/504 = dany serwer map chwilowo lezy — probujemy nastepny.
    private static final String[] OVERPASS = {
            NsClient.NS_BASE + "/overpass",
            "https://overpass-api.de/api/interpreter",
            "https://overpass.kumi.systems/api/interpreter",
            "https://overpass.private.coffee/api/interpreter"};

    // Tylko miejsca, dla ktorych mamy SENSOWNA podpowiedz: znane typy (kawiarnia, apteka, bank…)
    // albo prawdziwy sklep (shop=*). Inne obiekty z nazwa — przystanki "X skrzyzowanie", wiaty,
    // fontanny, laweczki — dostawaly ogolna rade "dowiedz sie co maja w ofercie", bez sensu.
    private static final java.util.regex.Pattern BAD_NAME = java.util.regex.Pattern.compile(
            "(?iu)skrzy[żz]owanie|przystan|rondo|p[ęe]tla|parking|zajezdni|wiata|w[ęe]ze[łl] |dworzec autobus|stacja [łl]adowania|toalet|\\bn/ż|\\bnż$");

    private static String placeType(JSONObject tags) {
        String am = tags.optString("amenity", ""), sh = tags.optString("shop", ""), le = tags.optString("leisure", ""), to = tags.optString("tourism", "");
        if (!am.isEmpty()) return Places.MAP.containsKey(am) && !am.startsWith("_") ? am : (!sh.isEmpty() ? "_shop" : null);
        if (!sh.isEmpty()) return Places.MAP.containsKey(sh) && !sh.startsWith("_") ? sh : "_shop";
        if (!le.isEmpty()) { String t = "garden".equals(le) ? "park" : le; return Places.MAP.containsKey(t) ? t : null; }
        if (!to.isEmpty()) return Places.MAP.containsKey(to) ? to : null;
        return null;
    }

    private static List<Object[]> overpass(double lat, double lon, String[] err) {
        List<Object[]> out = new ArrayList<>();
        // lzejsze zapytanie (tylko miejsca z nazwa, 3 km) — ciezkie konczylo sie przekroczeniem czasu
        String a = "(around:3000," + lat + "," + lon + ")", b = "(around:2000," + lat + "," + lon + ")";
        String q = "[out:json][timeout:15];(node[\"amenity\"][\"name\"]" + a + ";node[\"shop\"][\"name\"]" + a + ";node[\"leisure\"~\"park|garden|sports_centre\"][\"name\"]" + a
                + ";node[\"tourism\"~\"museum|attraction\"][\"name\"]" + a + ";way[\"shop\"][\"name\"]" + b + ";way[\"amenity\"][\"name\"]" + b + ";way[\"leisure\"~\"park|garden\"][\"name\"]" + b + ";);out center tags 400;";
        StringBuilder errs = new StringBuilder();
        for (String srv : OVERPASS) {
            try {
                JSONArray els = new JSONObject(http("POST", srv, "data=" + NsClient.enc(q), 20000)).optJSONArray("elements");
                for (int i = 0; els != null && i < els.length(); i++) {
                    JSONObject el = els.optJSONObject(i);
                    JSONObject tags = el == null ? null : el.optJSONObject("tags");
                    if (tags == null) continue;
                    String name = tags.optString("name", tags.optString("name:pl", ""));
                    if (name.isEmpty()) continue;
                    JSONObject center = el.optJSONObject("center");
                    double la = el.has("lat") ? el.optDouble("lat", 0) : center != null ? center.optDouble("lat", 0) : 0;
                    double lo = el.has("lon") ? el.optDouble("lon", 0) : center != null ? center.optDouble("lon", 0) : 0;
                    if (la == 0) continue;
                    String type = placeType(tags);
                    if (type == null || BAD_NAME.matcher(name).find()) continue; // przystanki, skrzyzowania itp.
                    out.add(new Object[]{name, dist(lat, lon, la, lo), type});
                }
                if (els != null) return out; // ten serwer odpowiedzial (nawet pusto) — koniec
            } catch (Exception e) {
                if (errs.length() > 0) errs.append(", ");
                errs.append(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            }
        }
        err[0] = errs.toString();
        return out;
    }

    // Awaryjnie Nominatim — wyszukiwanie OGRANICZONE do okolicy (viewbox + bounded=1; wczesniej
    // lat/lon byly ignorowane i wracaly miejsca z calego swiata). Po kolei, 1 zapytanie/s (zasady OSM).
    private static List<Object[]> nominatimFallback(double lat, double lon, String[] err) {
        List<Object[]> out = new ArrayList<>();
        double dLat = 0.03, dLon = 0.03 / Math.max(0.2, Math.cos(Math.toRadians(lat)));
        String vb = (lon - dLon) + "," + (lat + dLat) + "," + (lon + dLon) + "," + (lat - dLat);
        String[][] types = {{"sklep", "supermarket"}, {"kawiarnia", "cafe"}, {"restauracja", "restaurant"}, {"apteka", "pharmacy"}, {"poczta", "post_office"}, {"park", "park"}};
        boolean anyOk = false;
        for (String[] t : types) {
            try {
                String url = "https://nominatim.openstreetmap.org/search?q=" + NsClient.enc(t[0]) + "&viewbox=" + vb + "&bounded=1&format=json&limit=8&accept-language=pl";
                JSONArray arr = new JSONArray(http("GET", url, null, 12000));
                anyOk = true;
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject el = arr.optJSONObject(i);
                    if (el == null) continue;
                    String name = el.optString("name", "");
                    if (name.isEmpty()) name = el.optString("display_name", "").split(",")[0];
                    double la = Double.parseDouble(el.optString("lat", "0")), lo = Double.parseDouble(el.optString("lon", "0"));
                    if (la == 0 || BAD_NAME.matcher(name).find()) continue;
                    out.add(new Object[]{name, dist(lat, lon, la, lo), t[1]});
                }
                Thread.sleep(1100);
            } catch (Exception e) { if (!anyOk) { err[0] = (err[0] == null ? "" : err[0] + "; ") + "Nominatim: " + e.getMessage(); break; } }
        }
        if (anyOk && !out.isEmpty()) err[0] = null;
        return out;
    }

    private void showPlaces(LinearLayout card, List<Object[]> places, int from) {
        int to = Math.min(places.size(), from + 10);
        for (int i = from; i < to; i++) {
            Object[] p = places.get(i);
            Places.P info = Places.get((String) p[2]);
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.TOP);
            row.setPadding((int) (10 * d), (int) (8 * d), (int) (10 * d), (int) (8 * d));
            row.setBackground(Ui.rounded(Ui.col(a, R.color.pr_bg), 0, 0, 8 * d));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rp.topMargin = (int) (6 * d);
            row.addView(Ui.text(a, info.icon, 20f, R.color.pr_text), new LinearLayout.LayoutParams((int) (34 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
            LinearLayout txt = new LinearLayout(a);
            txt.setOrientation(LinearLayout.VERTICAL);
            TextView nm = Ui.text(a, p[0] + "  (" + p[1] + " m)", 13f, R.color.pr_text);
            nm.setTypeface(Typeface.DEFAULT_BOLD);
            txt.addView(nm);
            txt.addView(Ui.text(a, Places.tip((String) p[2], (String) p[0], ((String) p[0]).hashCode() + Calendar.getInstance().get(Calendar.DAY_OF_YEAR)), 12f, R.color.pr_muted));
            txt.addView(Ui.text(a, "→ " + L.cat(info.cat), 10f, R.color.pr_accent));
            row.addView(txt, Ui.weight(1f, 0));
            card.addView(row, rp);
        }
        if (to < places.size()) {
            Button more = Ui.button(a, L.f("Pokaż kolejne {0} (zostało {1})", Math.min(10, places.size() - to), places.size() - to), R.color.pr_accent, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = (int) (8 * d);
            card.addView(more, lp);
            more.setOnClickListener(v -> { card.removeView(more); showPlaces(card, places, to); });
        }
    }

    // ═════════════ PODSUMOWANIE / AKTYWNOSC / OCENY / KATEGORIE ═════════════
    private static String dayKey(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return c.get(Calendar.YEAR) + "-" + c.get(Calendar.DAY_OF_YEAR);
    }

    private static int streak(List<Rec> recs) {
        Set<String> days = new HashSet<>();
        for (Rec r : recs) days.add(dayKey(r.time));
        int s = 0;
        Calendar c = Calendar.getInstance();
        while (days.contains(dayKey(c.getTimeInMillis()))) { s++; c.add(Calendar.DAY_OF_YEAR, -1); }
        return s;
    }

    private static long parseDay(String s) {
        try { return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(s.substring(0, 10)).getTime(); }
        catch (Exception e) { return System.currentTimeMillis(); }
    }

    private void fillSummary(LinearLayout card, List<Rec> local, int nsTotal) {
        card.removeAllViews();
        long weekAgo = System.currentTimeMillis() - 7L * 86400000L;
        int week = 0;
        Map<String, Integer> weekCats = new LinkedHashMap<>();
        for (Rec r : local) if (r.time >= weekAgo) { week++; if (r.cat != null && !r.cat.isEmpty()) weekCats.put(r.cat, weekCats.getOrDefault(r.cat, 0) + 1); }
        int st = streak(local);
        LinearLayout row = Ui.row(a);
        row.addView(bigStat(String.valueOf(week), L.t("w tym tygodniu"), R.color.pr_accent), Ui.weight(1f, 0));
        row.addView(bigStat(st > 0 ? "🔥" + st : "—", L.t("dni z rzędu"), R.color.pr_accent), Ui.weight(1f, 0));
        row.addView(bigStat(String.valueOf(nsTotal >= 0 ? nsTotal : local.size()), nsTotal >= 0 ? L.t("łącznie w NS") : L.t("łącznie"), R.color.pr_purple), Ui.weight(1f, 0));
        card.addView(row);
        String top = null; int topN = 0;
        for (Map.Entry<String, Integer> e : weekCats.entrySet()) if (e.getValue() > topN) { topN = e.getValue(); top = e.getKey(); }
        if (top != null) {
            TextView tt = Ui.text(a, L.f("Najczęściej w tym tygodniu: {0} ({1}x)", L.cat(top), topN), 11f, R.color.pr_muted);
            tt.setGravity(Gravity.CENTER);
            tt.setPadding(0, (int) (10 * d), 0, 0);
            card.addView(tt);
        }
    }

    private View bigStat(String val, String label, int colorRes) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER);
        TextView v = Ui.text(a, val, 26f, colorRes);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setGravity(Gravity.CENTER);
        l.addView(v);
        TextView lb = Ui.text(a, label, 10f, R.color.pr_muted);
        lb.setGravity(Gravity.CENTER);
        l.addView(lb);
        return l;
    }

    private void fillActivity(LinearLayout card, List<Rec> local) {
        card.removeAllViews();
        card.addView(Ui.label(a, "📅 " + L.t("AKTYWNOŚĆ — OSTATNIE 5 TYGODNI")));
        Map<String, Integer> perDay = new LinkedHashMap<>();
        for (Rec r : local) perDay.put(dayKey(r.time), perDay.getOrDefault(dayKey(r.time), 0) + 1);
        int[] weeks = new int[5];
        Calendar now = Calendar.getInstance();
        for (int w = 4; w >= 0; w--) {
            int tot = 0;
            for (int dd = 0; dd < 7; dd++) {
                Calendar c = (Calendar) now.clone();
                c.add(Calendar.DAY_OF_YEAR, -(w * 7 + dd));
                tot += perDay.getOrDefault(dayKey(c.getTimeInMillis()), 0);
            }
            weeks[4 - w] = tot;
        }
        int st = streak(local);
        String motiv;
        if (st >= 3) motiv = "🔥 " + L.f("{0} dni z rzędu — tak trzymaj!", st);
        else if (weeks[4] > weeks[3] && weeks[3] > 0) motiv = "📈 " + L.f("Rośniesz! Ten tydzień: {0}, poprzedni: {1}", weeks[4], weeks[3]);
        else if (weeks[4] == 0) motiv = "💪 " + L.t("Wróć do treningu — jedno nagranie dziś to już sukces!");
        else motiv = "🎯 " + L.f("Utrzymaj tempo — w tym tygodniu: {0}", weeks[4]);
        TextView m = Ui.text(a, motiv, 13f, R.color.pr_text);
        m.setTypeface(Typeface.DEFAULT_BOLD);
        m.setPadding(0, 0, 0, (int) (10 * d));
        card.addView(m);

        int max = 1;
        for (int v : weeks) max = Math.max(max, v);
        LinearLayout bars = Ui.row(a);
        bars.setGravity(Gravity.BOTTOM);
        LinearLayout labels = Ui.row(a);
        String[] lbl = {L.t("-4 tyg."), L.t("-3 tyg."), L.t("-2 tyg."), L.t("-1 tydz."), L.t("ten tydz.")};
        for (int i = 0; i < 5; i++) {
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
            boolean cur = i == 4;
            int color = cur ? 0xFFE8820C : (weeks[i] == 0 ? Ui.col(a, R.color.pr_border) : 0xFFFFB74D);
            TextView n = Ui.text(a, weeks[i] > 0 ? String.valueOf(weeks[i]) : "", 10f, R.color.pr_text);
            n.setGravity(Gravity.CENTER);
            n.setTextColor(color);
            col.addView(n);
            View b = new View(a);
            b.setBackground(Ui.rounded(color, 0, 0, 5 * d));
            int h = (int) (Math.max(6, weeks[i] * 80.0 / max) * d);
            col.addView(b, new LinearLayout.LayoutParams((int) (34 * d), h));
            bars.addView(col, new LinearLayout.LayoutParams(0, (int) (100 * d), 1f));
            TextView l = Ui.text(a, lbl[i], 9f, cur ? R.color.pr_accent : R.color.pr_muted);
            l.setGravity(Gravity.CENTER);
            labels.addView(l, Ui.weight(1f, 0));
        }
        card.addView(bars);
        card.addView(labels);
    }

    private void fillReview(LinearLayout card, int reviewed, int correct) {
        card.removeAllViews();
        card.setVisibility(View.VISIBLE);
        card.addView(Ui.label(a, "✅ " + L.t("OCENA TRENERA")));
        int pct = reviewed > 0 ? Math.round(correct * 100f / reviewed) : 0;
        LinearLayout row = Ui.row(a);
        row.addView(bigStat(String.valueOf(reviewed), L.t("ocenionych"), R.color.pr_purple), Ui.weight(1f, 0));
        row.addView(bigStat(String.valueOf(correct), L.t("zaliczonych"), R.color.pr_accent), Ui.weight(1f, 0));
        row.addView(bigStat(pct + "%", L.t("skuteczność"), R.color.pr_accent), Ui.weight(1f, 0));
        card.addView(row);
    }

    private void fillCats(LinearLayout card, Map<String, Integer> counts, Map<String, Integer> correct, String source) {
        card.removeAllViews();
        card.addView(Ui.label(a, "📊 " + L.t("NAGRANIA WG KATEGORII")));
        List<Map.Entry<String, Integer>> l = new ArrayList<>(counts.entrySet());
        java.util.Collections.sort(l, (x, y) -> y.getValue() - x.getValue());
        if (l.isEmpty()) { card.addView(Ui.text(a, L.t("Brak nagrań z kategorią."), 12f, R.color.pr_muted)); return; }
        int max = l.get(0).getValue();
        for (int i = 0; i < Math.min(10, l.size()); i++) {
            Map.Entry<String, Integer> e = l.get(i);
            LinearLayout row = Ui.row(a);
            row.setPadding(0, (int) (3 * d), 0, (int) (3 * d));
            row.addView(Ui.text(a, L.cat(e.getKey()), 12f, R.color.pr_text), new LinearLayout.LayoutParams((int) (120 * d), LinearLayout.LayoutParams.WRAP_CONTENT));
            View b = bar(e.getValue() / (float) max, 0xFFE8820C, 9);
            b.setLayoutParams(Ui.weight(1f, 8 * d));
            row.addView(b);
            String val = String.valueOf(e.getValue());
            if (correct != null && correct.containsKey(e.getKey())) val += " (✓" + correct.get(e.getKey()) + ")";
            row.addView(Ui.text(a, val, 11f, R.color.pr_muted));
            card.addView(row);
        }
        TextView src = Ui.text(a, L.t("Źródło:") + " " + source, 9f, R.color.pr_muted);
        src.setPadding(0, (int) (6 * d), 0, 0);
        card.addView(src);
    }

    // ═════════════ OSIAGNIECIA (pelna lista, odznaki w siatce) ═════════════
    private void fillMilestones(LinearLayout card, Map<String, Integer> counts, int total) {
        card.removeAllViews();
        int done = 0;
        int[] prog = new int[Achievements.ALL.length];
        for (int i = 0; i < Achievements.ALL.length; i++) {
            Achievements.A m = Achievements.ALL[i];
            int cur = 0;
            if (m.cats == null) cur = total;
            else for (String c : m.cats) for (Map.Entry<String, Integer> e : counts.entrySet()) if (norm(e.getKey()).equals(norm(c))) cur += e.getValue();
            prog[i] = cur;
            if (cur >= m.count) done++;
        }
        card.addView(Ui.label(a, "🏆 " + L.t("OSIĄGNIĘCIA") + "  " + done + "/" + Achievements.ALL.length));
        String lastGroup = null;
        LinearLayout row = null;
        int inRow = 0;
        for (int i = 0; i < Achievements.ALL.length; i++) {
            Achievements.A m = Achievements.ALL[i];
            String g = Achievements.group(m);
            if (!g.equals(lastGroup)) {
                TextView gh = Ui.text(a, g, 11f, R.color.pr_muted);
                gh.setTypeface(Typeface.DEFAULT_BOLD);
                gh.setPadding(0, (int) (10 * d), 0, (int) (4 * d));
                card.addView(gh);
                lastGroup = g;
                row = null;
            }
            if (row == null || inRow == 3) {
                row = Ui.row(a);
                row.setGravity(Gravity.TOP);
                card.addView(row);
                inRow = 0;
            }
            row.addView(badge(m, prog[i]), Ui.weight(1f, inRow < 2 ? 6 * d : 0));
            inRow++;
            boolean groupEnds = i == Achievements.ALL.length - 1 || !Achievements.group(Achievements.ALL[i + 1]).equals(g);
            if (groupEnds) { while (inRow < 3) { row.addView(new View(a), Ui.weight(1f, inRow < 2 ? 6 * d : 0)); inRow++; } }
        }
    }

    // Odznaka: kolorowy "medal" z ikona, nazwa, pasek postepu. Zdobyta = zloty (Wystapienia: fioletowy).
    private View badge(Achievements.A m, int cur) {
        boolean done = cur >= m.count;
        LinearLayout b = new LinearLayout(a);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        int pad = (int) (8 * d);
        b.setPadding(pad / 2, pad, pad / 2, pad);
        int gold = m.special ? 0xFFB388FF : 0xFFFFC107;
        b.setBackground(Ui.rounded(done ? (gold & 0x00FFFFFF) | 0x2A000000 : Ui.col(a, R.color.pr_bg), done ? gold : Ui.col(a, R.color.pr_border), done ? 2 * d : d, 12 * d));
        TextView ic = Ui.text(a, m.icon, 26f, R.color.pr_text);
        ic.setGravity(Gravity.CENTER);
        int sz = (int) (50 * d);
        ic.setBackground(Ui.rounded(done ? gold : Ui.col(a, R.color.pr_border), 0, 0, sz / 2f));
        ic.setAlpha(done ? 1f : 0.45f);
        b.addView(ic, new LinearLayout.LayoutParams(sz, sz));
        TextView nm = Ui.text(a, m.label(), 10f, done ? R.color.pr_text : R.color.pr_muted);
        nm.setGravity(Gravity.CENTER);
        nm.setTypeface(done ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        nm.setMaxLines(3);
        nm.setPadding(0, (int) (4 * d), 0, (int) (4 * d));
        b.addView(nm);
        b.addView(bar(Math.min(1f, cur / (float) m.count), done ? 0xFF00C853 : 0xFFE8820C, 5));
        TextView pr = Ui.text(a, done ? "✓" : Math.min(cur, m.count) + "/" + m.count, 9f, done ? R.color.pr_accent : R.color.pr_muted);
        pr.setGravity(Gravity.CENTER);
        b.addView(pr);
        if (done) b.setOnClickListener(v -> android.widget.Toast.makeText(a, m.icon + " " + m.label(), android.widget.Toast.LENGTH_SHORT).show());
        return b;
    }

    private static String norm(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .replace('ł', 'l').toLowerCase(Locale.ROOT).trim();
    }
}
