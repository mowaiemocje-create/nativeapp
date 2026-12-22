package com.pitchrec.nativetest;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

// 💬 Opis nagrania (notatka kursanta z ekranu opisu) → pole "description" nagrania w NS.
// Dotąd opis zostawał tylko w telefonie, więc trener nie widział go w panelu.
// push(): po wysłaniu nagrania. syncAll(): raz na uruchomienie — dosyła opisy starszych, już wysłanych nagrań
// (i opisy zmienione po wysłaniu).
public final class DescSync {
    private DescSync() { }
    private static volatile boolean ranAll = false;

    static String descOf(RecMeta m) { return m.note == null ? "" : m.note.trim(); }
    static String idOf(RecMeta m) { return !m.fixRecordId.isEmpty() ? m.fixRecordId : m.nsRecordId; }
    static boolean needs(RecMeta m) { String d = descOf(m); return "sent".equals(m.ns) && !idOf(m).isEmpty() && !d.isEmpty() && !d.equals(m.descSent); }

    public static void push(Context c, String token, String email, String fileName) { push(c, token, email, fileName, null); }

    private static void push(Context c, String token, String email, String fileName, Runnable next) {
        if (token == null || token.isEmpty()) { if (next != null) next.run(); return; }
        final Context ac = c.getApplicationContext();
        RecMeta m = RecMeta.load(ac, fileName);
        if (!needs(m)) { if (next != null) next.run(); return; }
        final String d = descOf(m);
        NsClient.setDescription(token, email, idOf(m), d, r -> {
            if (r.ok) { RecMeta m2 = RecMeta.load(ac, fileName); m2.descSent = d; m2.save(ac, fileName); }
            if (next != null) next.run();
        });
    }

    /** raz na uruchomienie aplikacji: dosyła brakujące opisy (po kolei, maks. 200 na raz) */
    public static void syncAll(Context c, String token, String email) {
        if (ranAll || token == null || token.isEmpty()) return;
        ranAll = true;
        final Context ac = c.getApplicationContext();
        final List<String> todo = new ArrayList<>();
        for (String f : RecMeta.allNames(ac)) { if (needs(RecMeta.load(ac, f))) todo.add(f); if (todo.size() >= 200) break; }
        step(ac, token, email, todo, 0);
    }

    private static void step(Context c, String token, String email, List<String> todo, int i) {
        if (i >= todo.size()) return;
        push(c, token, email, todo.get(i), () -> step(c, token, email, todo, i + 1));
    }
}
