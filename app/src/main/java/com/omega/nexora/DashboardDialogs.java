package com.omega.nexora;

import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Interactive Dashboard Dialogs:
 * - Supabase Auth session management (Sign In, Sign Up, Token Refresh, Sign Out)
 * - Canonical Project & Schema Identity Inspector + Post-Activation Summary + Validate Schema trigger
 * - Manual Payment Transaction creation (`MANUAL` source)
 * - Transaction Metadata editor (syncs permitted updates to Supabase)
 * - Multi-criteria Dashboard Filter builder (with Transaction Type)
 * - Local vs Remote vs Local+Remote deletion confirmations
 * - Safe Verified Cleanup confirmation
 */
public final class DashboardDialogs {
    private DashboardDialogs() {}

    public static void showSupabaseAuthDialog(MainActivity act, Runnable onChanged) {
        final SupabaseAuthManager.Session current = SupabaseAuthManager.loadSession(act);
        ScrollView sv = new ScrollView(act);
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(act, 20);
        box.setPadding(padH, Ui.dp(act, 8), padH, Ui.dp(act, 8));
        sv.addView(box);

        TextView tvStatus = new TextView(act);
        tvStatus.setTextSize(13f);
        if (current.isSignedIn()) {
            tvStatus.setTextColor(ContextCompat.getColor(act, R.color.nx_mint));
            tvStatus.setText(act.getString(R.string.auth_dialog_status_in_fmt,
                    current.email.isEmpty() ? current.userId : current.email,
                    Ui.ltr(act, current.supabaseUrl)));
        } else {
            tvStatus.setTextColor(ContextCompat.getColor(act, R.color.nx_text_secondary));
            tvStatus.setText(R.string.auth_dialog_status_out);
        }
        tvStatus.setPadding(0, 0, 0, Ui.dp(act, 8));
        box.addView(tvStatus);

        String prefillUrl = current.supabaseUrl;
        if (prefillUrl.isEmpty()) {
            for (Project p : Projects.all(act)) {
                if (p.isSupabaseBackend() && !p.resolvedHttpsEndpoint().isEmpty()) {
                    prefillUrl = p.resolvedHttpsEndpoint();
                    break;
                }
            }
        }

        EditText etUrl = styledInput(act, R.string.hint_auth_supabase_url,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        if (!prefillUrl.isEmpty()) etUrl.setText(prefillUrl);
        EditText etAnonKey = styledInput(act, R.string.hint_auth_publishable_key,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        if (!current.publishableKey.isEmpty()) etAnonKey.setText(current.publishableKey);
        EditText etEmail = styledInput(act, R.string.hint_auth_email,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        if (!current.email.isEmpty()) etEmail.setText(current.email);
        EditText etPass = styledInput(act, R.string.hint_auth_password,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        box.addView(etUrl);
        box.addView(etAnonKey);
        box.addView(etEmail);
        box.addView(etPass);

        TextView tvMsg = new TextView(act);
        tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_error));
        tvMsg.setPadding(0, Ui.dp(act, 8), 0, 0);
        box.addView(tvMsg);

        TextView tvRefreshBtn = null;
        if (current.isSignedIn() && !current.refreshToken.isEmpty()) {
            tvRefreshBtn = new TextView(act);
            tvRefreshBtn.setText(R.string.btn_auth_refresh);
            tvRefreshBtn.setTextColor(ContextCompat.getColor(act, R.color.nx_primary_cyan));
            tvRefreshBtn.setMinHeight(Ui.dp(act, 48));
            tvRefreshBtn.setPadding(0, Ui.dp(act, 10), 0, Ui.dp(act, 4));
            tvRefreshBtn.setClickable(true);
            tvRefreshBtn.setFocusable(true);
            box.addView(tvRefreshBtn);
        }

        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.auth_dialog_title)
                .setView(sv)
                .setPositiveButton(R.string.btn_auth_sign_in, null)
                .setNeutralButton(current.isSignedIn() ? R.string.btn_auth_sign_out : R.string.btn_auth_sign_up, null)
                .setNegativeButton(R.string.btn_cancel, null);

        AlertDialog dlg = b.create();
        final TextView refreshActionView = tvRefreshBtn;
        dlg.setOnShowListener(d -> {
            View btnSignIn = dlg.getButton(DialogInterface.BUTTON_POSITIVE);
            View btnNeutral = dlg.getButton(DialogInterface.BUTTON_NEUTRAL);

            if (refreshActionView != null) {
                refreshActionView.setOnClickListener(rv -> {
                    refreshActionView.setEnabled(false);
                    tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_primary_cyan));
                    tvMsg.setText(R.string.status_verifying);
                    Thread t = new Thread(() -> {
                        String err = "";
                        try {
                            SupabaseAuthManager.refreshSession(act);
                        } catch (Exception e) {
                            err = e.getMessage() != null ? SupabasePoolerConfig.scrubSecrets(e.getMessage()) : "ERROR";
                        }
                        final String fErr = err;
                        act.runOnUiThread(() -> {
                            refreshActionView.setEnabled(true);
                            if (fErr.isEmpty()) {
                                Toast.makeText(act, R.string.toast_auth_refreshed, Toast.LENGTH_SHORT).show();
                                dlg.dismiss();
                                if (onChanged != null) onChanged.run();
                            } else {
                                tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_error));
                                tvMsg.setText(act.getString(R.string.toast_auth_failed_fmt, fErr));
                            }
                        });
                    }, "nexora-auth-refresh");
                    t.setDaemon(true);
                    t.start();
                });
            }

            btnSignIn.setOnClickListener(v -> {
                String u = etUrl.getText().toString().trim();
                String k = etAnonKey.getText().toString().trim();
                String em = etEmail.getText().toString().trim();
                String pw = etPass.getText().toString();
                if (u.isEmpty() || k.isEmpty() || em.isEmpty() || pw.isEmpty()) {
                    tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_error));
                    tvMsg.setText(R.string.err_auth_fields_required);
                    return;
                }
                btnSignIn.setEnabled(false);
                btnNeutral.setEnabled(false);
                tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_primary_cyan));
                tvMsg.setText(R.string.status_verifying);
                Thread t = new Thread(() -> {
                    String err = "";
                    try {
                        SupabaseAuthManager.signInWithPassword(act, u, k, em, pw);
                    } catch (Exception e) {
                        err = e.getMessage() != null ? SupabasePoolerConfig.scrubSecrets(e.getMessage()) : "ERROR";
                    }
                    final String fErr = err;
                    act.runOnUiThread(() -> {
                        btnSignIn.setEnabled(true);
                        btnNeutral.setEnabled(true);
                        if (fErr.isEmpty()) {
                            Toast.makeText(act, R.string.toast_auth_signed_in, Toast.LENGTH_SHORT).show();
                            dlg.dismiss();
                            if (onChanged != null) onChanged.run();
                        } else {
                            tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_error));
                            tvMsg.setText(act.getString(R.string.toast_auth_failed_fmt, fErr));
                        }
                    });
                }, "nexora-auth-signin");
                t.setDaemon(true);
                t.start();
            });

            btnNeutral.setOnClickListener(v -> {
                if (current.isSignedIn()) {
                    btnSignIn.setEnabled(false);
                    btnNeutral.setEnabled(false);
                    Thread t = new Thread(() -> {
                        SupabaseAuthManager.signOut(act);
                        act.runOnUiThread(() -> {
                            Toast.makeText(act, R.string.toast_auth_signed_out, Toast.LENGTH_SHORT).show();
                            dlg.dismiss();
                            if (onChanged != null) onChanged.run();
                        });
                    }, "nexora-auth-signout");
                    t.setDaemon(true);
                    t.start();
                    return;
                }
                String u = etUrl.getText().toString().trim();
                String k = etAnonKey.getText().toString().trim();
                String em = etEmail.getText().toString().trim();
                String pw = etPass.getText().toString();
                if (u.isEmpty() || k.isEmpty() || em.isEmpty() || pw.isEmpty()) {
                    tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_error));
                    tvMsg.setText(R.string.err_auth_fields_required);
                    return;
                }
                btnSignIn.setEnabled(false);
                btnNeutral.setEnabled(false);
                tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_primary_cyan));
                tvMsg.setText(R.string.status_verifying);
                Thread t = new Thread(() -> {
                    String err = "";
                    boolean pendingConfirm = false;
                    try {
                        SupabaseAuthManager.AuthResult res = SupabaseAuthManager.signUpWithEmail(act, u, k, em, pw);
                        pendingConfirm = res.confirmationPending;
                    } catch (Exception e) {
                        err = e.getMessage() != null ? SupabasePoolerConfig.scrubSecrets(e.getMessage()) : "ERROR";
                    }
                    final String fErr = err;
                    final boolean fPending = pendingConfirm;
                    act.runOnUiThread(() -> {
                        btnSignIn.setEnabled(true);
                        btnNeutral.setEnabled(true);
                        if (!fErr.isEmpty()) {
                            tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_error));
                            tvMsg.setText(act.getString(R.string.toast_auth_failed_fmt, fErr));
                        } else if (fPending) {
                            tvMsg.setTextColor(ContextCompat.getColor(act, R.color.nx_mint));
                            tvMsg.setText(R.string.toast_auth_signup_confirm);
                        } else {
                            Toast.makeText(act, R.string.toast_auth_signed_in, Toast.LENGTH_SHORT).show();
                            dlg.dismiss();
                            if (onChanged != null) onChanged.run();
                        }
                    });
                }, "nexora-auth-signup");
                t.setDaemon(true);
                t.start();
            });
        });

        dlg.show();
        GlowStyleHelper.styleDialog(dlg);
        NexoraTypography.applyToTree(box);
    }

    public static void showActivationSuccessDialog(MainActivity act, Project p) {
        if (p == null) return;
        String body = formatCanonicalIdentityBody(act, p);
        AlertDialog dlg = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.activation_summary_title)
                .setMessage(body)
                .setPositiveButton(R.string.btn_ok, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    static String formatCanonicalIdentityBody(MainActivity act, Project p) {
        String notAssigned = act.getString(R.string.not_assigned_value);
        String projId = !p.backendProjectId.isEmpty() ? p.backendProjectId : p.id;
        String canonicalName = !p.canonicalProjectName.isEmpty() ? p.canonicalProjectName : p.name;
        String readerId = !p.readerId.isEmpty() ? p.readerId : notAssigned;
        // Never fabricate reader_name when omitted by key-gen backend
        String readerName = !p.readerName.isEmpty()
                ? p.readerName
                : act.getString(R.string.reader_name_gap);
        String readerKeyId = !p.readerKeyId.isEmpty() ? p.readerKeyId : notAssigned;
        String provider = p.providerLabel(act);
        String validatedStr = p.lastValidatedAt > 0
                ? Ui.ltr(act, Ui.time(act, p.lastValidatedAt))
                : act.getString(R.string.sync_never);

        StringBuilder sb = new StringBuilder(act.getString(
                R.string.inspect_body_fmt,
                Ui.ltr(act, projId),
                p.name,
                canonicalName,
                Ui.ltr(act, readerId),
                readerName,
                Ui.ltr(act, readerKeyId),
                p.activationStatus,
                p.keyStatus,
                provider,
                Ui.count(act, p.schemaVersion),
                p.schemaCheckStatus,
                validatedStr
        ));
        if (p.keyTypeId != null && !p.keyTypeId.trim().isEmpty()) {
            String typeLabel = (p.keyTypeName != null && !p.keyTypeName.trim().isEmpty())
                    ? p.keyTypeName.trim() : p.keyTypeId.trim();
            sb.append(act.getString(R.string.inspect_key_type_line_fmt, typeLabel, Ui.ltr(act, p.keyTypeId.trim())));
        }
        if (p.installationId != null && !p.installationId.trim().isEmpty()) {
            sb.append(act.getString(R.string.inspect_installation_line_fmt, Ui.ltr(act, p.installationId.trim())));
        }
        if (p.keyPermissions != null && !p.keyPermissions.trim().isEmpty()) {
            sb.append(act.getString(R.string.inspect_permissions_line_fmt, Ui.ltr(act, p.keyPermissions.trim())));
        }
        if (p.keyExpiresAt != null && !p.keyExpiresAt.trim().isEmpty()) {
            sb.append(act.getString(R.string.inspect_expires_line_fmt, Ui.ltr(act, p.keyExpiresAt.trim())));
        }
        return sb.toString();
    }

    public static String localizedTxType(Context ctx, String rawType) {
        if (SmsParser.TX_CASH_IN.equals(rawType)) return ctx.getString(R.string.tx_type_cash_in);
        if (SmsParser.TX_SEND_MONEY.equals(rawType)) return ctx.getString(R.string.tx_type_send_money);
        if (SmsParser.TX_CASH_OUT.equals(rawType)) return ctx.getString(R.string.tx_type_cash_out);
        if (SmsParser.TX_PAYMENT.equals(rawType)) return ctx.getString(R.string.tx_type_payment);
        if (SmsParser.TX_CONFIRMATION.equals(rawType)) return ctx.getString(R.string.tx_type_confirmation);
        return ctx.getString(R.string.tx_type_payment_received);
    }

    public static void showInspectProjectDialog(MainActivity act, Project p, Runnable onUpdated) {
        String msg = formatCanonicalIdentityBody(act, p);

        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.inspect_dialog_title)
                .setMessage(msg)
                .setNegativeButton(R.string.btn_close, null);

        if (p.isSupabaseBackend() && p.hasProjectScopedAuth()) {
            b.setPositiveButton(R.string.btn_validate_schema, (d, w) -> {
                Thread t = new Thread(() -> {
                    String err = "";
                    try {
                        if (p.hasPlatformCredential() || p.hasUniversalPlatformCredential()) {
                            Sync.verifyPlatformStatusNow(act, p);
                        }
                        Sync.verifySchemaAndIdentityNow(act, p);
                    } catch (Exception e) {
                        err = e.getMessage() != null ? e.getMessage() : BackendAuthorization.CODE_SCHEMA_INVALID;
                    }
                    final String finalErr = err;
                    act.runOnUiThread(() -> {
                        if (finalErr.isEmpty()) {
                            Toast.makeText(act, R.string.toast_schema_validated, Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(act,
                                    act.getString(R.string.toast_schema_validation_failed, finalErr),
                                    Toast.LENGTH_LONG).show();
                        }
                        if (onUpdated != null) onUpdated.run();
                    });
                }, "nexora-schema-inspect");
                t.setDaemon(true);
                t.start();
            });
        } else if (p.hasPlatformCredential() || p.hasUniversalPlatformCredential()) {
            b.setPositiveButton(R.string.btn_verify_reader_status, (d, w) -> {
                Thread t = new Thread(() -> {
                    String err = "";
                    try {
                        Sync.verifyPlatformStatusNow(act, p);
                    } catch (Exception e) {
                        err = e.getMessage() != null ? e.getMessage() : BackendAuthorization.CODE_INSTALLATION_REVOKED;
                    }
                    final String finalErr = err;
                    act.runOnUiThread(() -> {
                        if (finalErr.isEmpty()) {
                            Toast.makeText(act, R.string.toast_reader_status_verified, Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(act,
                                    act.getString(R.string.toast_reader_status_failed_fmt, finalErr),
                                    Toast.LENGTH_LONG).show();
                        }
                        if (onUpdated != null) onUpdated.run();
                    });
                }, "nexora-reader-status");
                t.setDaemon(true);
                t.start();
            });
        }
        AlertDialog dlg = b.show();
        GlowStyleHelper.styleDialog(dlg);
    }

    public static void showManualPaymentDialog(MainActivity act, Runnable onSaved) {
        List<Project> eligible = new ArrayList<>();
        for (Project p : Projects.all(act)) {
            if (p.active && !Projects.isDeleted(act, p.id)) eligible.add(p);
        }
        if (eligible.isEmpty()) {
            Toast.makeText(act, R.string.err_no_project_available, Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(act, 20);
        box.setPadding(padH, Ui.dp(act, 8), padH, 0);

        Spinner spProject = new Spinner(act);
        List<String> projNames = new ArrayList<>(eligible.size());
        for (Project p : eligible) projNames.add(p.name);
        spProject.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, projNames));
        box.addView(spProject);

        Spinner spProvider = new Spinner(act);
        final String[] provVals = {"bkash", "nagad", "rocket"};
        String[] provLabels = {Ui.methodName("bkash"), Ui.methodName("nagad"), Ui.methodName("rocket")};
        spProvider.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, provLabels));
        box.addView(spProvider);

        Spinner spType = new Spinner(act);
        final String[] txTypeVals = {
                SmsParser.TX_PAYMENT_RECEIVED,
                SmsParser.TX_CASH_IN,
                SmsParser.TX_SEND_MONEY,
                SmsParser.TX_CASH_OUT,
                SmsParser.TX_PAYMENT
        };
        final String[] dirVals = {"CREDIT", "CREDIT", "DEBIT", "DEBIT", "DEBIT"};
        String[] txTypeLabels = new String[txTypeVals.length];
        for (int i = 0; i < txTypeVals.length; i++) {
            txTypeLabels[i] = localizedTxType(act, txTypeVals[i]) + " (" + dirVals[i] + ")";
        }
        spType.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, txTypeLabels));
        box.addView(spType);

        EditText etTrx = styledInput(act, R.string.hint_manual_trx, InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        EditText etAmount = styledInput(act, R.string.hint_manual_amount, InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText etParty = styledInput(act, R.string.hint_manual_party, InputType.TYPE_CLASS_PHONE);
        EditText etSim = styledInput(act, R.string.hint_manual_sim, InputType.TYPE_CLASS_NUMBER);
        etSim.setText("0");
        box.addView(etTrx);
        box.addView(etAmount);
        box.addView(etParty);
        box.addView(etSim);

        TextView tvErr = new TextView(act);
        tvErr.setTextColor(ContextCompat.getColor(act, R.color.nx_error));
        tvErr.setPadding(0, Ui.dp(act, 6), 0, 0);
        box.addView(tvErr);

        AlertDialog dlg = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.manual_dialog_title)
                .setView(box)
                .setPositiveButton(R.string.btn_save, null)
                .setNegativeButton(R.string.btn_cancel, null)
                .create();

        dlg.setOnShowListener(d -> dlg.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String trx = etTrx.getText().toString().trim().toUpperCase(Locale.US);
            if (!SmsParser.isValidTrxId(trx)) {
                tvErr.setText(R.string.err_manual_trx_invalid);
                return;
            }
            double amt;
            try {
                amt = Double.parseDouble(etAmount.getText().toString().trim());
            } catch (Exception e) {
                tvErr.setText(R.string.err_manual_amount_invalid);
                return;
            }
            if (!Double.isFinite(amt) || amt <= 0 || amt > 100_000_000.0) {
                tvErr.setText(R.string.err_manual_amount_invalid);
                return;
            }

            int pIdx = Math.max(0, spProject.getSelectedItemPosition());
            Project owner = eligible.get(pIdx);
            int provIdx = Math.max(0, spProvider.getSelectedItemPosition());
            String provider = provVals[provIdx];
            int tIdx = Math.max(0, spType.getSelectedItemPosition());
            String txType = txTypeVals[tIdx];
            String direction = dirVals[tIdx];
            String party = etParty.getText().toString().trim();
            int sim = 0;
            try {
                int parsedSim = Integer.parseInt(etSim.getText().toString().trim());
                if (parsedSim >= 0 && parsedSim <= 2) sim = parsedSim;
            } catch (Exception ignored) { }

            long now = System.currentTimeMillis();
            Sms manual = new Sms(
                    "man_" + now + "_" + (int) (Math.random() * 10000),
                    Ui.methodName(provider),
                    "",
                    now,
                    provider,
                    trx,
                    amt,
                    "CREDIT".equals(direction) ? party : "",
                    sim,
                    Sms.OwnershipState.ASSIGNED,
                    owner.id,
                    Sms.SYNC_PENDING,
                    1
            );
            manual.transactionType = txType;
            manual.direction = direction;
            manual.receiverNumber = "DEBIT".equals(direction) ? party : "";
            manual.sourceType = Sms.SOURCE_MANUAL;
            manual.transactionAt = now;
            manual.scopeCategory = "DEBIT".equals(direction) ? "PAYMENT_DEBIT" : SmsRedactor.CAT_PAYMENT_CREDIT;

            boolean added = Store.add(act, manual);
            if (!added) {
                tvErr.setText(R.string.toast_manual_duplicate);
                return;
            }
            dlg.dismiss();
            SyncScheduler.enqueueImmediate(act);
            Toast.makeText(act, R.string.toast_manual_saved, Toast.LENGTH_SHORT).show();
            if (onSaved != null) onSaved.run();
        }));
        dlg.show();
        GlowStyleHelper.styleDialog(dlg);
        NexoraTypography.applyToTree(box);
    }

    public static void showEditTransactionDialog(MainActivity act, Sms s, Runnable onSaved) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(act, 20);
        box.setPadding(padH, Ui.dp(act, 8), padH, 0);

        EditText etFrom = styledInput(act, R.string.hint_edit_sender, InputType.TYPE_CLASS_PHONE);
        etFrom.setText(s.from);
        EditText etReceiver = styledInput(act, R.string.hint_edit_receiver, InputType.TYPE_CLASS_PHONE);
        etReceiver.setText(s.receiverNumber);
        EditText etAccount = styledInput(act, R.string.hint_edit_account,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final String originalAccountNumber = s.accountNumber != null ? s.accountNumber : "";
        etAccount.setText("");
        TextView tvToggleAccount = new TextView(act);
        tvToggleAccount.setText("Show account number");
        tvToggleAccount.setTextColor(ContextCompat.getColor(act, R.color.neon_text_primary));
        tvToggleAccount.setPadding(0, Ui.dp(act, 6), 0, Ui.dp(act, 4));
        final boolean[] accountVisible = new boolean[]{false};
        tvToggleAccount.setOnClickListener(v -> {
            accountVisible[0] = !accountVisible[0];
            if (accountVisible[0]) {
                etAccount.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
                if ((etAccount.getText() == null || etAccount.getText().length() == 0) && !originalAccountNumber.isEmpty()) {
                    etAccount.setText(originalAccountNumber);
                }
                tvToggleAccount.setText("Hide account number");
            } else {
                etAccount.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
                etAccount.setText("");
                tvToggleAccount.setText("Show account number");
            }
            etAccount.setSelection(etAccount.getText() != null ? etAccount.getText().length() : 0);
        });
        box.addView(etFrom);
        box.addView(etReceiver);
        box.addView(etAccount);
        box.addView(tvToggleAccount);

        final EditText etAmount;
        if (s.isManual() && !s.isUploaded()) {
            etAmount = styledInput(act, R.string.hint_edit_amount_manual,
                    InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            etAmount.setText(Ui.money(s.amount));
            box.addView(etAmount);
        } else {
            etAmount = null;
        }

        AlertDialog dlg = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.edit_tx_title)
                .setView(box)
                .setPositiveButton(R.string.btn_save, (d, w) -> {
                    final String newFrom = etFrom.getText().toString().trim();
                    final String newRecv = etReceiver.getText().toString().trim();
                    final String newAcc = etAccount.getText().toString().trim();
                    double parsedAmt = s.amount;
                    if (etAmount != null) {
                        try {
                            double a = Double.parseDouble(etAmount.getText().toString().trim());
                            if (Double.isFinite(a) && a > 0 && a <= 100_000_000.0) {
                                parsedAmt = a;
                            }
                        } catch (Exception ignored) { }
                    }
                    final double finalAmt = parsedAmt;
                    Store.update(act, s.id, x -> {
                        x.from = newFrom;
                        x.receiverNumber = newRecv;
                        x.accountNumber = newAcc;
                        x.amount = finalAmt;
                    });
                    Project owner = Projects.findById(act, s.ownerProjectId);
                    if (owner != null && owner.isSupabaseBackend() && owner.hasProjectScopedAuth() && s.isUploaded()) {
                        Thread t = new Thread(() -> {
                            String remoteErr = "";
                            try {
                                JSONObject patch = new JSONObject()
                                        .put("sender", newFrom)
                                        .put("receiverNumber", newRecv)
                                        .put("accountNumber", newAcc);
                                Api.updateSupabasePaymentMetadata(owner, s.trx, patch);
                            } catch (Exception e) {
                                remoteErr = e.getMessage() != null ? e.getMessage() : "ERROR";
                            }
                            final String fErr = remoteErr;
                            act.runOnUiThread(() -> {
                                if (fErr.isEmpty()) {
                                    Toast.makeText(act, R.string.toast_tx_updated, Toast.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(act,
                                            act.getString(R.string.toast_remote_update_failed, fErr),
                                            Toast.LENGTH_LONG).show();
                                }
                                if (onSaved != null) onSaved.run();
                            });
                        }, "nexora-edit-meta");
                        t.setDaemon(true);
                        t.start();
                    } else {
                        Toast.makeText(act, R.string.toast_tx_updated, Toast.LENGTH_SHORT).show();
                        if (onSaved != null) onSaved.run();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
        NexoraTypography.applyToTree(box);
    }

    public static void showFilterDialog(MainActivity act, DashboardFilter filter, Runnable onApplied) {
        LinearLayout box = new LinearLayout(act);
        box.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(act, 20);
        box.setPadding(padH, Ui.dp(act, 8), padH, 0);

        // Project selector
        List<Project> allProjs = Projects.all(act);
        List<String> projIds = new ArrayList<>();
        List<String> projLabels = new ArrayList<>();
        projIds.add("");
        projLabels.add(act.getString(R.string.filter_project_label) + ": " + act.getString(R.string.filter_all_values));
        for (Project p : allProjs) {
            projIds.add(p.id);
            projLabels.add(act.getString(R.string.filter_project_label) + ": " + p.name);
        }
        Spinner spProj = new Spinner(act);
        spProj.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, projLabels));
        int pSel = projIds.indexOf(filter.projectId);
        if (pSel >= 0) spProj.setSelection(pSel);
        box.addView(spProj);

        // Provider selector
        final String[] provIds = {"", "bkash", "nagad", "rocket"};
        String[] provLabels = {
                act.getString(R.string.filter_provider_label) + ": " + act.getString(R.string.filter_all_values),
                Ui.methodName("bkash"),
                Ui.methodName("nagad"),
                Ui.methodName("rocket")
        };
        Spinner spProv = new Spinner(act);
        spProv.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, provLabels));
        for (int i = 0; i < provIds.length; i++) if (provIds[i].equals(filter.provider)) spProv.setSelection(i);
        box.addView(spProv);

        // Transaction type selector
        final String[] txTypeIds = {
                "",
                SmsParser.TX_PAYMENT_RECEIVED,
                SmsParser.TX_CASH_IN,
                SmsParser.TX_SEND_MONEY,
                SmsParser.TX_CASH_OUT,
                SmsParser.TX_PAYMENT
        };
        String[] txTypeLabels = {
                act.getString(R.string.filter_tx_type_label) + ": " + act.getString(R.string.filter_all_values),
                localizedTxType(act, SmsParser.TX_PAYMENT_RECEIVED),
                localizedTxType(act, SmsParser.TX_CASH_IN),
                localizedTxType(act, SmsParser.TX_SEND_MONEY),
                localizedTxType(act, SmsParser.TX_CASH_OUT),
                localizedTxType(act, SmsParser.TX_PAYMENT)
        };
        Spinner spTxType = new Spinner(act);
        spTxType.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, txTypeLabels));
        for (int i = 0; i < txTypeIds.length; i++) {
            if (txTypeIds[i].equalsIgnoreCase(filter.transactionType)) spTxType.setSelection(i);
        }
        box.addView(spTxType);

        // Source selector
        final String[] srcIds = {"", Sms.SOURCE_SMS, Sms.SOURCE_MANUAL};
        String[] srcLabels = {
                act.getString(R.string.filter_source_label) + ": " + act.getString(R.string.filter_all_values),
                act.getString(R.string.tx_source_sms),
                act.getString(R.string.tx_source_manual)
        };
        Spinner spSrc = new Spinner(act);
        spSrc.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, srcLabels));
        for (int i = 0; i < srcIds.length; i++) if (srcIds[i].equals(filter.sourceType)) spSrc.setSelection(i);
        box.addView(spSrc);

        // Date range selector
        String[] dateLabels = {
                act.getString(R.string.filter_date_label) + ": " + act.getString(R.string.filter_all_values),
                act.getString(R.string.filter_today),
                act.getString(R.string.filter_last_7d),
                act.getString(R.string.filter_last_30d)
        };
        Spinner spDate = new Spinner(act);
        spDate.setAdapter(new ArrayAdapter<>(act, android.R.layout.simple_spinner_dropdown_item, dateLabels));
        spDate.setSelection(Math.max(0, Math.min(3, filter.dateRangeMode)));
        box.addView(spDate);

        EditText etMinAmt = styledInput(act, R.string.filter_min_amount_hint,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (filter.minAmount > 0.0) etMinAmt.setText(Ui.money(filter.minAmount));
        box.addView(etMinAmt);

        AlertDialog dlg = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.filter_dialog_title)
                .setView(box)
                .setPositiveButton(R.string.btn_apply_filters, (d, w) -> {
                    filter.projectId = projIds.get(Math.max(0, spProj.getSelectedItemPosition()));
                    filter.provider = provIds[Math.max(0, spProv.getSelectedItemPosition())];
                    filter.transactionType = txTypeIds[Math.max(0, spTxType.getSelectedItemPosition())];
                    filter.sourceType = srcIds[Math.max(0, spSrc.getSelectedItemPosition())];
                    filter.dateRangeMode = Math.max(0, spDate.getSelectedItemPosition());
                    double min = 0.0;
                    try {
                        double a = Double.parseDouble(etMinAmt.getText().toString().trim());
                        if (Double.isFinite(a) && a > 0) min = a;
                    } catch (Exception ignored) { }
                    filter.minAmount = min;
                    if (onApplied != null) onApplied.run();
                })
                .setNeutralButton(R.string.btn_reset_filters, (d, w) -> {
                    filter.reset();
                    if (onApplied != null) onApplied.run();
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
        NexoraTypography.applyToTree(box);
    }

    public static void showDeleteRecordsDialog(MainActivity act, List<Sms> targets, Runnable onDone) {
        if (targets == null || targets.isEmpty()) return;
        String[] opts = {
                act.getString(R.string.delete_opt_local_only),
                act.getString(R.string.delete_opt_remote_only),
                act.getString(R.string.delete_opt_local_and_remote)
        };
        AlertDialog dlg = new MaterialAlertDialogBuilder(act)
                .setTitle(R.string.delete_tx_scope_title)
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        executeScopedDelete(act, targets, which, onDone);
                        return;
                    }
                    AlertDialog confirmDlg = new MaterialAlertDialogBuilder(act)
                            .setTitle(R.string.confirm_remote_delete_title)
                            .setMessage(act.getString(
                                    R.string.confirm_remote_delete_message_fmt,
                                    Ui.count(act, targets.size())))
                            .setPositiveButton(R.string.btn_confirm_delete_remote,
                                    (cd, cw) -> executeScopedDelete(act, targets, which, onDone))
                            .setNegativeButton(R.string.btn_cancel, null)
                            .show();
                    GlowStyleHelper.styleDialog(confirmDlg);
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    private static void executeScopedDelete(MainActivity act, List<Sms> targets, int mode, Runnable onDone) {
        if (mode == 0) {
            // Local Only
            Set<String> ids = new HashSet<>(targets.size());
            for (Sms s : targets) ids.add(s.id);
            int removed = Store.deleteLocalBatch(act, ids);
            Toast.makeText(act, act.getString(R.string.toast_deleted_local_fmt, Ui.count(act, removed)), Toast.LENGTH_SHORT).show();
            if (onDone != null) onDone.run();
            return;
        }

        // Mode 1 (Remote Only) or Mode 2 (Local & Remote)
        final boolean alsoDeleteLocal = (mode == 2);
        Thread t = new Thread(() -> {
            Map<String, Project> byId = new HashMap<>();
            for (Project p : Projects.all(act)) byId.put(p.id, p);

            int remoteDeleted = 0;
            int remoteSkippedOrFailed = 0;
            Set<String> localIdsToRemove = new HashSet<>();

            for (Sms s : targets) {
                Project owner = byId.get(s.ownerProjectId);
                if (owner != null && owner.isSupabaseBackend() && owner.hasProjectScopedAuth() && s.isUploaded()) {
                    try {
                        JSONObject res = Api.deleteSupabasePaymentRemote(owner, s.trx);
                        if (res.optBoolean("deleted", false) || !s.isUploaded()) {
                            remoteDeleted++;
                            if (alsoDeleteLocal) localIdsToRemove.add(s.id);
                        } else {
                            remoteSkippedOrFailed++;
                            if (alsoDeleteLocal) localIdsToRemove.add(s.id);
                        }
                    } catch (Exception e) {
                        remoteSkippedOrFailed++;
                    }
                } else {
                    remoteSkippedOrFailed++;
                    if (alsoDeleteLocal) localIdsToRemove.add(s.id);
                }
            }

            if (alsoDeleteLocal && !localIdsToRemove.isEmpty()) {
                Store.deleteLocalBatch(act, localIdsToRemove);
            }

            final int rDel = remoteDeleted;
            final int rFail = remoteSkippedOrFailed;
            act.runOnUiThread(() -> {
                if (rDel == 0 && !alsoDeleteLocal && rFail > 0) {
                    Toast.makeText(act, R.string.toast_remote_delete_unsupported, Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(act,
                            act.getString(R.string.toast_deleted_remote_fmt, Ui.count(act, rDel), Ui.count(act, rFail)),
                            Toast.LENGTH_LONG).show();
                }
                if (onDone != null) onDone.run();
            });
        }, "nexora-remote-delete");
        t.setDaemon(true);
        t.start();
    }

    private static EditText styledInput(Context ctx, int hintRes, int inputType) {
        EditText et = new EditText(ctx);
        et.setHint(hintRes);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setMinHeight(Ui.dp(ctx, 48));
        et.setTextColor(ContextCompat.getColor(ctx, R.color.nx_text_primary));
        et.setHintTextColor(ContextCompat.getColor(ctx, R.color.nx_text_muted));
        et.setPadding(Ui.dp(ctx, 12), Ui.dp(ctx, 8), Ui.dp(ctx, 12), Ui.dp(ctx, 8));
        GlowStyleHelper.attachInputFocusGlow(et, null);
        return et;
    }
}
