package com.omega.nexora;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * targets: projectId -> state
 *   0 = waiting to upload, 1 = uploaded (unused), 2 = used by a player, 3 = blocked (used in another project)
 */
public class Sms {
    public final String id;
    public final String address;
    public final String body;
    public final long time;
    public final String method;     // bkash | nagad | rocket
    public final String trx;        // "" if this SMS is not an incoming payment
    public final double amount;
    public final String from;
    public final int slot;          // 0 unknown, 1 = SIM 1, 2 = SIM 2
    public final Map<String, Integer> targets = new ConcurrentHashMap<>();

    public Sms(String id, String address, String body, long time, String method,
               String trx, double amount, String from, int slot) {
        this.id = id; this.address = address; this.body = body; this.time = time; this.method = method;
        this.trx = trx; this.amount = amount; this.from = from; this.slot = slot;
    }

    public boolean isPayment() { return !trx.isEmpty(); }

    public boolean isUsed() {
        for (int v : targets.values()) if (v == 2) return true;
        return false;
    }

    /** true when every target project already has it (and at least one project matched). */
    public boolean isUploaded() {
        if (targets.isEmpty()) return false;
        for (int v : targets.values()) if (v == 0) return false;
        return true;
    }

    public JSONObject toJson() {
        try {
            JSONObject t = new JSONObject();
            for (Map.Entry<String, Integer> e : targets.entrySet()) t.put(e.getKey(), e.getValue());
            return new JSONObject().put("id", id).put("address", address).put("body", body).put("time", time)
                    .put("method", method).put("trx", trx).put("amount", amount).put("from", from)
                    .put("slot", slot).put("targets", t);
        } catch (JSONException e) { return new JSONObject(); }
    }

    public static Sms fromJson(JSONObject o) throws JSONException {
        Sms s = new Sms(o.getString("id"), o.optString("address"), o.optString("body"), o.optLong("time"),
                o.optString("method"), o.optString("trx"), o.optDouble("amount", 0.0), o.optString("from"),
                o.optInt("slot"));
        JSONObject t = o.optJSONObject("targets");
        if (t != null) {
            Iterator<String> it = t.keys();
            while (it.hasNext()) { String k = it.next(); s.targets.put(k, t.optInt(k)); }
        }
        return s;
    }
}
