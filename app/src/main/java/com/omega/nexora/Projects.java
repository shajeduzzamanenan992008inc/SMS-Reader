package com.omega.nexora;

import android.content.Context;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class Projects {
    private Projects() {}

    public interface Mut { void apply(Project p); }

    private static List<Project> cache = null;

    private static synchronized List<Project> load(Context c) {
        if (cache != null) return cache;
        List<Project> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Prefs.sp(c).getString("projects", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(Project.fromJson(a.getJSONObject(i)));
        } catch (Exception ignored) { }
        cache = out;
        return out;
    }

    private static void save(Context c) {
        JSONArray a = new JSONArray();
        for (Project p : cache) a.put(p.toJson());
        Prefs.sp(c).edit().putString("projects", a.toString()).apply();
    }

    public static synchronized List<Project> all(Context c) { return new ArrayList<>(load(c)); }
    public static synchronized boolean hasAny(Context c) { return !load(c).isEmpty(); }
    public static synchronized void add(Context c, Project p) { load(c).add(p); save(c); }

    public static synchronized void remove(Context c, String id) {
        Iterator<Project> it = load(c).iterator();
        while (it.hasNext()) if (it.next().id.equals(id)) it.remove();
        save(c);
    }

    public static synchronized void update(Context c, String id, Mut m) {
        for (Project p : load(c)) {
            if (p.id.equals(id)) { m.apply(p); save(c); return; }
        }
    }
}
