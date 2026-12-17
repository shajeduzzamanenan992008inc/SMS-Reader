package com.omega.nexora;

import org.json.JSONException;
import org.json.JSONObject;

/** One website / game project = one Firebase database + one Reader Key. */
public class Project {
    public final String id;
    public String name;
    public final String dbUrl;
    public final String key;
    public int slot;            // 0 = any SIM, 1 = SIM 1, 2 = SIM 2
    public String methods;      // "" = all, otherwise e.g. "bkash,nagad"
    public boolean active = true;
    public long lastOk = 0L;
    public String lastError = "";

    public Project(String id, String name, String dbUrl, String key, int slot, String methods) {
        this.id = id; this.name = name; this.dbUrl = dbUrl; this.key = key;
        this.slot = slot; this.methods = methods;
    }

    public boolean accepts(String method, int smsSlot) {
        if (!active) return false;
        if (!methods.isEmpty() && !java.util.Arrays.asList(methods.split(",")).contains(method)) return false;
        if (slot != 0 && smsSlot != 0 && slot != smsSlot) return false;   // unknown SIM (0) is accepted, never silently dropped
        return true;
    }

    public String filterText() {
        String sim = slot == 1 ? "SIM 1" : slot == 2 ? "SIM 2" : "যেকোনো SIM";
        String m;
        if (methods.isEmpty()) {
            m = "সব মেথড";
        } else {
            StringBuilder sb = new StringBuilder();
            for (String s : methods.split(",")) {
                if (sb.length() > 0) sb.append(", ");
                sb.append(Ui.methodName(s));
            }
            m = sb.toString();
        }
        return sim + " • " + m;
    }

    public JSONObject toJson() {
        try {
            return new JSONObject().put("id", id).put("name", name).put("dbUrl", dbUrl).put("key", key)
                    .put("slot", slot).put("methods", methods).put("active", active)
                    .put("lastOk", lastOk).put("lastError", lastError);
        } catch (JSONException e) { return new JSONObject(); }
    }

    public static Project fromJson(JSONObject o) throws JSONException {
        Project p = new Project(o.getString("id"), o.optString("name"), o.getString("dbUrl"), o.getString("key"),
                o.optInt("slot"), o.optString("methods"));
        p.active = o.optBoolean("active", true);
        p.lastOk = o.optLong("lastOk");
        p.lastError = o.optString("lastError");
        return p;
    }
}
