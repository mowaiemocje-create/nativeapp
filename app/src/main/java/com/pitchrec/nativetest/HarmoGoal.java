package com.pitchrec.nativetest;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

// CEL DNIA z harmonogramu (pewne dane z NS): ile brakuje zaliczonych/wyslanych nagran i ile dni
// zostalo -> ile nagran dziennie, czy tempo wystarcza. Wynik w ustawieniach (goal_*), liczony
// najwyzej co 30 min. Na ekranie DAW: "🎯 Dziś: 1/2 nagrań · w tym tempie zdążysz ✓".
public final class HarmoGoal {

    private HarmoGoal() { }
    private static boolean busy = false;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("app_settings", Context.MODE_PRIVATE); }

    private static boolean freshNext = false;
    public static void refresh(Context c, Runnable done) {
        SharedPreferences p = prefs(c);
        String token = p.getString("ns_token", null);
        if (token == null || busy || System.currentTimeMillis() - p.getLong("goal_at", 0L) < 30 * 60 * 1000L) { if (done != null) done.run(); return; }
        busy = true;
        freshNext = p.getLong("goal_at", 0L) == 0L; // po wysłaniu nagrania — serwer liczy od razu
        String email = p.getString("ns_email", "");
        String today = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new java.util.Date());
        NsClient.request("GET", "/visit_dates?page=1&page_size=50&sort_by=date&sort_order=asc&date_from=" + today, token, email, null, null, r1 -> {
            JSONObject v = firstWithReqs(r1);
            if (v != null) { withVisit(c, token, email, v, done); return; }
            NsClient.request("GET", "/visit_dates?page=1&page_size=50&sort_by=date&sort_order=desc", token, email, null, null, r2 -> {
                JSONObject last = firstWithReqs(r2);
                if (last == null) { if (r2.ok) save(c, false, 0, 0, 0, "", false, ""); busy = false; if (done != null) done.run(); return; }
                withVisit(c, token, email, last, done);
            });
        });
    }

    private static JSONArray coll(NsClient.Result r) {
        try {
            if (!r.ok) return null;
            String b = r.body.trim();
            return b.startsWith("[") ? new JSONArray(b) : new JSONObject(b).optJSONArray("collection");
        } catch (Exception e) { return null; }
    }

    // Harmonogram: ta sama kategoria dodana kilka razy -> jedna pozycja (suma wymaganych).
    // Inaczej kategoria pokazuje sie dwukrotnie, a postep liczy sie podwojnie.
    // 📅 Liczby harmonogramu NAJPIERW z /harmonogram/mine — policzone dokładnie jak w panelu trenera (okres od dnia
    // poprzedniej wizyty do dnia przed terminem, dogrywka, doliczenia trenera, system mowy). Odpowiedź przerabiamy na
    // ten sam kształt co /harmonogram-stats ({ok, byCategory}); gdy się nie uda — stara droga (harmonogram-stats + zapas z NS).
    public static void statsFor(String token, String email, String visitId, String fallbackQuery, NsClient.Callback cb) {
        String q = "/harmonogram/mine?ns_token=" + NsClient.enc(token) + "&ns_email=" + NsClient.enc(email) + "&ns_server=new";
        NsClient.backend("GET", q, null, r -> {
            JSONObject by = null;
            try {
                if (r.ok && r.body != null) {
                    JSONArray st = new JSONObject(r.body).optJSONArray("stats");
                    for (int i = 0; st != null && i < st.length(); i++) {
                        JSONObject p = st.optJSONObject(i);
                        if (p == null || !visitId.equals(p.optString("visit_id", ""))) continue;
                        by = new JSONObject();
                        JSONArray cats = p.optJSONArray("recorded_records_categories");
                        for (int j = 0; cats != null && j < cats.length(); j++) {
                            JSONObject c = cats.optJSONObject(j);
                            if (c == null || c.optString("category_id", "").isEmpty()) continue;
                            int all = c.optInt("all_records", 0), ok = c.optInt("correct_records", 0);
                            by.put(c.optString("category_id"), new JSONObject().put("category_name", c.optString("category_name", ""))
                                    .put("sent", all).put("correct", ok).put("reviewed", ok));
                        }
                        break;
                    }
                }
            } catch (Exception e) { by = null; }
            if (by != null) {
                NsClient.Result res = new NsClient.Result();
                res.ok = true; res.status = 200;
                try { res.body = new JSONObject().put("ok", true).put("panel", true).put("byCategory", by).toString(); } catch (Exception e) { res.body = "{}"; }
                cb.done(res);
                return;
            }
            NsClient.backend("GET", fallbackQuery, null, cb);
        });
    }

    public static JSONArray mergeReqs(JSONArray reqs) {
        JSONArray out = new JSONArray();
        if (reqs == null) return out;
        java.util.Map<String, JSONObject> by = new java.util.HashMap<>();
        for (int i = 0; i < reqs.length(); i++) {
            JSONObject q = reqs.optJSONObject(i);
            if (q == null) continue;
            JSONObject cat = q.optJSONObject("record_category");
            String id = cat != null ? cat.optString("id", "") : "";
            String nm = cat != null ? (cat.optString("name_pl", "").isEmpty() ? cat.optString("name", "") : cat.optString("name_pl", "")) : "";
            String k = !id.isEmpty() ? id : "n:" + nm.trim().toLowerCase(Locale.ROOT).replaceAll("\\s*/\\s*", " ").replaceAll("\\s+", " ");
            try {
                JSONObject have = by.get(k);
                if (have != null) { have.put("records_count", have.optInt("records_count", 0) + q.optInt("records_count", 0)); continue; }
                JSONObject cp = new JSONObject(q.toString());
                by.put(k, cp);
                out.put(cp);
            } catch (Exception e) { out.put(q); }
        }
        return out;
    }

    private static JSONObject firstWithReqs(NsClient.Result r) {
        JSONArray arr = coll(r);
        for (int i = 0; arr != null && i < arr.length(); i++) {
            JSONObject v = arr.optJSONObject(i);
            JSONArray q = v != null ? v.optJSONArray("visit_record_requirements") : null;
            if (q != null && q.length() > 0) return v;
        }
        return null;
    }

    private static void withVisit(Context c, String token, String email, JSONObject visit, Runnable done) {
        String vDate = visit.optString("date", ""), vId = visit.optString("id", "");
        NsClient.request("GET", "/visit_dates?page=1&page_size=50&sort_by=date&sort_order=desc", token, email, null, null, r -> {
            String start = null;
            JSONArray arr = coll(r);
            for (int i = 0; arr != null && i < arr.length(); i++) {
                JSONObject v = arr.optJSONObject(i);
                if (v == null || vId.equals(v.optString("id", ""))) continue;
                String dd = v.optString("date", "");
                JSONArray pq = v.optJSONArray("visit_record_requirements");
                if (pq == null || pq.length() == 0) continue; // poprzedni HARMONOGRAM = poprzedni termin z wymaganiami (zwykły dzień spotkania bez wymagań nie ucina okresu — inaczej liczby spadały do zera)
                if (!dd.isEmpty() && dd.compareTo(vDate) < 0) { start = HarmoGoal.dayAfter(dd); break; } // nagrania z dnia poprzedniego harmonogramu naleza do starego okresu
            }
            if (start == null) start = visit.optString("created_at", "1970-01-01");
            String from = start.length() >= 10 ? start.substring(0, 10) : start;
            String to = vDate.length() >= 10 ? vDate.substring(0, 10) : vDate;
            String q = "/harmonogram-stats/from-ns?ns_token=" + NsClient.enc(token) + "&ns_email=" + NsClient.enc(email) + "&ns_server=new&date_from=" + from + "&date_to=" + to + (freshNext ? "&fresh=1" : "");
            statsFor(token, email, vId, q, rs -> {
                try {
                    JSONObject by = null;
                    JSONObject dj = new JSONObject(rs.body);
                    if (dj.optBoolean("ok", false)) by = dj.optJSONObject("byCategory");
                    JSONArray reqs = mergeReqs(visit.optJSONArray("visit_record_requirements"));
                    int totReq = 0, totCorrect = 0, totSent = 0;
                    for (int i = 0; reqs != null && i < reqs.length(); i++) {
                        JSONObject rq = reqs.optJSONObject(i);
                        if (rq == null) continue;
                        JSONObject cat = rq.optJSONObject("record_category");
                        String cid = cat != null ? cat.optString("id", "") : "";
                        int need = rq.optInt("records_count", 0), sent = 0, correct = 0;
                        if (by != null && by.optJSONObject(cid) != null) { sent = by.optJSONObject(cid).optInt("sent", 0); correct = by.optJSONObject(cid).optInt("correct", 0); }
                        totReq += need; totCorrect += Math.min(correct, need); totSent += Math.min(sent, need);
                    }
                    long deadline = parse(to), now = System.currentTimeMillis();
                    boolean active = deadline + 86400000L > now;
                    int daysLeft = (int) Math.max(1, Math.ceil((deadline + 86400000L - now) / 86400000.0));
                    int missing = Math.max(0, totReq - totCorrect), toSend = Math.max(0, totReq - totSent);
                    int perDay = (int) Math.ceil(Math.max(missing, toSend) / (double) daysLeft);
                    long st = parse(from);
                    int elapsed = (int) Math.max(1, Math.ceil((now - st) / 86400000.0));
                    boolean onTrack = totSent / (double) elapsed >= Math.max(missing, toSend) / (double) daysLeft - 0.01;
                    String dl = to.length() >= 10 ? to.substring(8, 10) + "." + to.substring(5, 7) : to;
                    save(c, active && totReq > 0, perDay, missing, daysLeft, dl, onTrack, to);
                } catch (Exception e) { }
                busy = false;
                if (done != null) done.run();
            });
        });
    }

    private static long parse(String d) {
        try { return new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d.substring(0, 10)).getTime(); } catch (Exception e) { return 0L; }
    }

    private static void save(Context c, boolean active, int perDay, int missing, int daysLeft, String dl, boolean onTrack, String endDay) {
        prefs(c).edit().putLong("goal_at", System.currentTimeMillis()).putBoolean("goal_active", active).putString("goal_end", endDay == null ? "" : endDay)
                .putInt("goal_per_day", perDay).putInt("goal_missing", missing).putInt("goal_days", daysLeft)
                .putString("goal_deadline", dl).putBoolean("goal_on_track", onTrack).apply();
    }

    // "2026-10-01" -> "2026-10-02"
    public static String dayAfter(String d) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return f.format(new java.util.Date(f.parse(d.substring(0, 10)).getTime() + 86400000L));
        } catch (Exception e) { return d; }
    }

    // KONIEC HARMONOGRAMU: ostatni harmonogram juz minal (i nie ma nowego) — apka nie wysyla
    // wtedy powiadomien (przypomnienia, oceny, dostepnosc, dni telefonu). Wracaja same, gdy
    // trener doda nowy harmonogram (sprawdzane w tle co ~30 min).
    public static boolean ended(Context c) {
        SharedPreferences p = prefs(c);
        if (p.getString("ns_token", null) == null) return false;
        String end = p.getString("goal_end", "");
        if (end.length() < 10) return false;
        return System.currentTimeMillis() > parse(end) + 86400000L;
    }

    public static void invalidate(Context c) { prefs(c).edit().putLong("goal_at", 0L).apply(); }
}
