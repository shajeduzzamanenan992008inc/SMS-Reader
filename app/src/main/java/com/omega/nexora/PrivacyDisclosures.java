package com.omega.nexora;

import android.content.Context;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * Play-compliant prominent disclosure dialogs shown strictly before requesting
 * sensitive permissions, special-use foreground monitoring, or battery exemption.
 */
public final class PrivacyDisclosures {
    private PrivacyDisclosures() {}

    public static boolean needsDisclosure(Context ctx, String key) {
        return !Prefs.disclosureAccepted(ctx, key);
    }

    public static boolean hasAccepted(Context ctx, String key) {
        return Prefs.disclosureAccepted(ctx, key);
    }

    public static void showSmsDisclosure(MainActivity act, Runnable onContinue) {
        showDisclosureDialog(
                act,
                Prefs.DISCLOSURE_SMS,
                R.string.disclosure_sms_title,
                R.string.disclosure_sms_message,
                onContinue
        );
    }

    public static void showBackgroundDisclosure(MainActivity act, Runnable onContinue) {
        showDisclosureDialog(
                act,
                Prefs.DISCLOSURE_BACKGROUND,
                R.string.disclosure_bg_title,
                R.string.disclosure_bg_message,
                onContinue
        );
    }

    public static void showBatteryDisclosure(MainActivity act, Runnable onContinue) {
        showDisclosureDialog(
                act,
                Prefs.DISCLOSURE_BATTERY,
                R.string.disclosure_battery_title,
                R.string.disclosure_battery_message,
                onContinue
        );
    }

    private static void showDisclosureDialog(
            MainActivity act,
            String consentKey,
            int titleRes,
            int messageRes,
            Runnable onContinue
    ) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;
        AlertDialog dlg = new MaterialAlertDialogBuilder(act)
                .setTitle(titleRes)
                .setMessage(messageRes)
                .setPositiveButton(R.string.disclosure_btn_continue, (d, w) -> {
                    Prefs.setDisclosureAccepted(act, consentKey, true);
                    if (onContinue != null) onContinue.run();
                })
                .setNegativeButton(R.string.disclosure_btn_not_now, null)
                .create();
        dlg.show();
        GlowStyleHelper.styleDialog(dlg);
    }

    public static void showPrivacySummaryDialog(MainActivity act) {
        if (act == null || act.isFinishing() || act.isDestroyed()) return;

        ScrollView sv = new ScrollView(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(act, 20);
        int padV = Ui.dp(act, 8);
        box.setPadding(padH, padV, padH, padV);
        sv.addView(box);

        addSection(act, box, R.string.disclosure_sms_title, R.string.disclosure_sms_message);
        addSection(act, box, R.string.disclosure_bg_title, R.string.disclosure_bg_message);
        addSection(act, box, R.string.disclosure_battery_title, R.string.disclosure_battery_message);
        addSection(act, box, R.string.scope_payment_only, R.string.scope_locked_notice);

        AlertDialog dlg = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.privacy_summary_title)
                .setView(sv)
                .setPositiveButton(R.string.btn_close, null)
                .create();
        dlg.show();
        GlowStyleHelper.styleDialog(dlg);
        NexoraTypography.applyToTree(box);
    }

    private static void addSection(Context ctx, LinearLayout parent, int titleRes, int bodyRes) {
        TextView title = new TextView(ctx);
        title.setText(titleRes);
        title.setTextColor(ContextCompat.getColor(ctx, R.color.nx_primary_cyan));
        title.setTextSize(14f);
        title.setTypeface(title.getTypeface(), android.graphics.Typeface.BOLD);
        title.setPadding(0, Ui.dp(ctx, 10), 0, Ui.dp(ctx, 4));
        parent.addView(title);

        TextView body = new TextView(ctx);
        body.setText(bodyRes);
        body.setTextColor(ContextCompat.getColor(ctx, R.color.nx_text_secondary));
        body.setTextSize(13f);
        body.setLineSpacing(Ui.dp(ctx, 2), 1.0f);
        body.setPadding(0, 0, 0, Ui.dp(ctx, 6));
        parent.addView(body);
    }
}
