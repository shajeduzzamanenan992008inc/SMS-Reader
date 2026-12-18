package com.omega.nexora;

import android.content.Context;

import java.util.Calendar;
import java.util.Locale;

/**
 * Multi-dimensional client filter state for the NexOra Payment Transactions Dashboard.
 */
public class DashboardFilter {

    public static final int DATE_ALL = 0;
    public static final int DATE_TODAY = 1;
    public static final int DATE_LAST_7D = 2;
    public static final int DATE_LAST_30D = 3;

    public String projectId = "";       // "" = all projects
    public String provider = "";        // "" = all, or bkash / nagad / rocket
    public String transactionType = ""; // "" = all, or PAYMENT_RECEIVED / CASH_IN / SEND_MONEY / CASH_OUT / PAYMENT
    public String sourceType = "";      // "" = all, or SMS / MANUAL
    public int dateRangeMode = DATE_ALL;
    public double minAmount = 0.0;

    public void reset() {
        projectId = "";
        provider = "";
        transactionType = "";
        sourceType = "";
        dateRangeMode = DATE_ALL;
        minAmount = 0.0;
    }

    public boolean hasExtraFilters() {
        return !projectId.isEmpty()
                || !provider.isEmpty()
                || !transactionType.isEmpty()
                || !sourceType.isEmpty()
                || dateRangeMode != DATE_ALL
                || minAmount > 0.0;
    }

    public String signature() {
        return projectId + "|" + provider + "|" + transactionType + "|" + sourceType + "|" + dateRangeMode + "|" + minAmount;
    }

    public boolean matches(Context ctx, Sms s, String query, int chipId) {
        if (s == null || !s.isPayment()) return false;

        boolean chipPass;
        if (chipId == R.id.chipUnused) {
            chipPass = !s.isUsed();
        } else if (chipId == R.id.chipUsed) {
            chipPass = s.isUsed();
        } else if (chipId == R.id.chipPending) {
            chipPass = s.canEnterUploadQueue();
        } else if (chipId == R.id.chipFailed) {
            chipPass = s.lifecycle == Sms.SyncLifecycle.FAILED
                    || s.lifecycle == Sms.SyncLifecycle.RETRY_REQUIRED
                    || s.lifecycle == Sms.SyncLifecycle.BLOCKED
                    || s.ownershipState == Sms.OwnershipState.AMBIGUOUS
                    || s.ownershipState == Sms.OwnershipState.UNASSIGNED;
        } else if (chipId == R.id.chipManual) {
            chipPass = s.isManual();
        } else {
            chipPass = true;
        }
        if (!chipPass) return false;

        if (!projectId.isEmpty() && !projectId.equals(s.ownerProjectId)) {
            return false;
        }
        if (!provider.isEmpty() && !provider.equalsIgnoreCase(s.method)) {
            return false;
        }
        if (!transactionType.isEmpty() && !transactionType.equalsIgnoreCase(s.transactionType)) {
            return false;
        }
        if (!sourceType.isEmpty() && !sourceType.equalsIgnoreCase(s.sourceType)) {
            return false;
        }
        if (minAmount > 0.0 && s.amount < minAmount) {
            return false;
        }
        if (dateRangeMode != DATE_ALL) {
            long threshold = startThresholdMs(dateRangeMode);
            if (s.time < threshold) return false;
        }

        if (query != null && !query.isEmpty()) {
            String q = query.toLowerCase(Locale.ROOT);
            boolean hit = (s.trx != null && s.trx.toLowerCase(Locale.ROOT).contains(q))
                    || Ui.money(s.amount).contains(q)
                    || Ui.money(ctx, s.amount).toLowerCase(Locale.ROOT).contains(q)
                    || (s.from != null && s.from.toLowerCase(Locale.ROOT).contains(q))
                    || (s.receiverNumber != null && s.receiverNumber.toLowerCase(Locale.ROOT).contains(q))
                    || (s.transactionType != null && s.transactionType.toLowerCase(Locale.ROOT).contains(q));
            if (!hit) return false;
        }
        return true;
    }

    private static long startThresholdMs(int mode) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        if (mode == DATE_LAST_7D) {
            c.add(Calendar.DAY_OF_YEAR, -6);
        } else if (mode == DATE_LAST_30D) {
            c.add(Calendar.DAY_OF_YEAR, -29);
        }
        return c.getTimeInMillis();
    }
}
