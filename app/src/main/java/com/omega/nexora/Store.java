package com.omega.nexora;

import android.content.Context;

import org.json.JSONArray;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/** Local history of captured SMS (newest first), kept in a private file. */
public final class Store {
    private Store() {}

    public interface Mut { void apply(Sms s); }

    private static final String FILE = "sms_store.json";
    private static final int MAX = 500;
    private static List<Sms> list = null;

    private static synchronized List<Sms> load(Context c) {
        if (list != null) return list;
        List<Sms> out = new ArrayList<>();
        File f = new File(c.getFilesDir(), FILE);
        if (f.exists()) {
            try (FileInputStream in = new FileInputStream(f)) {
                byte[] buf = new byte[(int) f.length()];
                int off = 0;
                while (off < buf.length) {
                    int n = in.read(buf, off, buf.length - off);
                    if (n < 0) break;
                    off += n;
                }
                JSONArray a = new JSONArray(new String(buf, 0, off, "UTF-8"));
                for (int i = 0; i < a.length(); i++) out.add(Sms.fromJson(a.getJSONObject(i)));
            } catch (Exception ignored) { }
        }
        if (out.isEmpty()) {   // main file unreadable -> try leftover temp
            File t = new File(c.getFilesDir(), FILE + ".tmp");
            if (t.exists() && !f.exists()) t.renameTo(f);
        }
        list = out;
        return out;
    }

    private static void save(Context c) {
        JSONArray a = new JSONArray();
        for (Sms s : list) a.put(s.toJson());
        // write to a temp file first, then rename: a crash / kill mid-write can no longer wipe the history
        File tmp = new File(c.getFilesDir(), FILE + ".tmp");
        File dst = new File(c.getFilesDir(), FILE);
        try (FileOutputStream os = new FileOutputStream(tmp)) {
            os.write(a.toString().getBytes("UTF-8"));
            os.getFD().sync();
        } catch (Exception e) { return; }
        if (!tmp.renameTo(dst)) { dst.delete(); tmp.renameTo(dst); }
    }

    public static synchronized List<Sms> all(Context c) { return new ArrayList<>(load(c)); }

    /** false if a payment with the same TrxID is already stored. */
    public static synchronized boolean add(Context c, Sms s) {
        List<Sms> l = load(c);
        if (!s.trx.isEmpty()) {
            for (Sms x : l) if (x.trx.equals(s.trx)) return false;
        } else {
            for (Sms x : l) if (x.trx.isEmpty() && x.address.equals(s.address) && x.body.equals(s.body)
                    && Math.abs(x.time - s.time) < 120000L) return false;
        }
        l.add(0, s);
        while (l.size() > MAX) l.remove(l.size() - 1);
        save(c);
        return true;
    }

    public static synchronized void update(Context c, String id, Mut m) {
        for (Sms s : load(c)) {
            if (s.id.equals(id)) { m.apply(s); save(c); return; }
        }
    }

    public static synchronized void clear(Context c) { load(c).clear(); save(c); }
}
