package com.omega.nexora;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class SmsAdapter extends RecyclerView.Adapter<SmsAdapter.VH> {

    public interface OnClick { void onClick(Sms s); }
    public interface OnSelectionChanged { void onSelectionChanged(int count); }

    private List<Sms> items = new ArrayList<>();
    private Map<String, String> names = Collections.emptyMap();
    private final OnClick onClick;
    private OnSelectionChanged onSelectionChanged;
    private boolean selectionMode = false;
    private final Set<String> selectedIds = new HashSet<>();

    public SmsAdapter(OnClick onClick) { this.onClick = onClick; }

    public void setOnSelectionChanged(OnSelectionChanged listener) {
        this.onSelectionChanged = listener;
    }

    public void setNames(Map<String, String> n) { names = n; }

    public void submit(List<Sms> list) {
        items = list;
        notifyDataSetChanged();
    }

    public boolean isSelectionMode() {
        return selectionMode;
    }

    public void setSelectionMode(boolean enabled) {
        if (this.selectionMode == enabled) return;
        this.selectionMode = enabled;
        if (!enabled) selectedIds.clear();
        notifyDataSetChanged();
        if (onSelectionChanged != null) onSelectionChanged.onSelectionChanged(selectedIds.size());
    }

    public void selectAllVisible() {
        if (!selectionMode) selectionMode = true;
        for (Sms s : items) selectedIds.add(s.id);
        notifyDataSetChanged();
        if (onSelectionChanged != null) onSelectionChanged.onSelectionChanged(selectedIds.size());
    }

    public List<Sms> selectedItems() {
        List<Sms> out = new ArrayList<>();
        for (Sms s : items) {
            if (selectedIds.contains(s.id)) out.add(s);
        }
        return out;
    }

    public int selectedCount() {
        return selectedIds.size();
    }

    private void toggleSelection(String id) {
        if (selectedIds.contains(id)) selectedIds.remove(id);
        else selectedIds.add(id);
        notifyDataSetChanged();
        if (onSelectionChanged != null) onSelectionChanged.onSelectionChanged(selectedIds.size());
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView method, methodName, amount, trx, txMeta, proj, time, state;
        VH(View v) {
            super(v);
            method = v.findViewById(R.id.tvMethod);
            amount = v.findViewById(R.id.tvAmount);
            trx = v.findViewById(R.id.tvTrx);
            txMeta = v.findViewById(R.id.tvTxMeta);
            methodName = v.findViewById(R.id.tvMethodName);
            proj = v.findViewById(R.id.tvProjects);
            time = v.findViewById(R.id.tvTime);
            state = v.findViewById(R.id.tvState);
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_sms, parent, false);
        TypedValue tv = new TypedValue();
        if (parent.getContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            v.setForeground(ContextCompat.getDrawable(parent.getContext(), tv.resourceId));
        }
        return new VH(v);
    }

    @Override
    public int getItemCount() { return items.size(); }

    static String stateLabel(Context ctx, Sms s) {
        if (s.ownershipState == Sms.OwnershipState.UNASSIGNED) return ctx.getString(R.string.state_unassigned);
        if (s.ownershipState == Sms.OwnershipState.AMBIGUOUS) return ctx.getString(R.string.state_ambiguous);
        if (s.ownershipState == Sms.OwnershipState.LEGACY_UNVERIFIED) return ctx.getString(R.string.state_legacy_unverified);
        if (s.lifecycle == Sms.SyncLifecycle.DELETED_PROJECT) return ctx.getString(R.string.state_deleted_project);
        if (s.lifecycle == Sms.SyncLifecycle.SYNCING) return ctx.getString(R.string.state_syncing);
        if (s.lifecycle == Sms.SyncLifecycle.RETRY_REQUIRED) return ctx.getString(R.string.state_retry_required);
        if (s.lifecycle == Sms.SyncLifecycle.FAILED) return ctx.getString(R.string.state_failed);
        switch (s.syncState) {
            case Sms.SYNC_PENDING: return ctx.getString(R.string.state_pending_upload);
            case Sms.SYNC_UPLOADED: return ctx.getString(R.string.state_unused);
            case Sms.SYNC_USED: return ctx.getString(R.string.state_used);
            case Sms.SYNC_AUTH_BLOCKED: return ctx.getString(R.string.state_auth_blocked);
            default: return ctx.getString(R.string.state_upload_disabled);
        }
    }

    private static void pillColor(TextView tv, @ColorRes int fgRes, @ColorRes int bgRes) {
        GlowStyleHelper.styleGlowPill(tv, fgRes, bgRes);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        final Sms s = items.get(position);
        final Context ctx = h.itemView.getContext();
        String mn = Ui.methodName(s.method);
        h.methodName.setText(mn);
        h.methodName.setTypeface(NexoraTypography.resolveUiTypeface(ctx, mn, true));
        h.methodName.setLetterSpacing(0f);
        h.methodName.setTextScaleX(1f);

        boolean isSelected = selectionMode && selectedIds.contains(s.id);
        h.method.setText(isSelected ? "\u2713" : (mn.isEmpty() ? "" : mn.substring(0, 1).toUpperCase(Locale.ROOT)));
        h.method.setTypeface(isSelected
                ? Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                : NexoraTypography.getOrbitron(ctx, true));
        h.method.setLetterSpacing(0f);
        h.method.setTextScaleX(1f);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        int mColor = isSelected ? ContextCompat.getColor(ctx, R.color.nx_primary_cyan) : Color.parseColor(Ui.methodColor(s.method));
        circle.setColor(mColor);
        circle.setStroke(Math.max(1, Ui.dp(ctx, 1)), 0x66FFFFFF);
        h.method.setBackground(circle);
        h.method.setPadding(0, 0, 0, 0);
        h.itemView.setBackgroundColor(isSelected
                ? ContextCompat.getColor(ctx, R.color.nx_cyan_surface)
                : Color.TRANSPARENT);

        h.time.setText(Ui.ltr(ctx, Ui.time(ctx, s.time)));
        h.time.setTypeface(NexoraTypography.resolveUiTypeface(ctx, h.time.getText(), false));
        h.time.setLetterSpacing(0f);
        h.time.setTextScaleX(1f);

        if (s.isPayment()) {
            h.amount.setText(Ui.ltr(ctx, ctx.getString(R.string.currency_amount_fmt, Ui.money(ctx, s.amount))));
            h.amount.setTypeface(NexoraTypography.resolveUiTypeface(ctx, h.amount.getText(), true));
            h.amount.setFontFeatureSettings("tnum");
            h.amount.setLetterSpacing(0f);
            h.amount.setTextScaleX(1f);
            h.trx.setText(ctx.getString(R.string.sms_trx_fmt, Ui.ltr(ctx, s.trx)));
            h.trx.setLetterSpacing(0f);
            h.trx.setTextScaleX(1f);

            if (h.txMeta != null) {
                String txLabel = DashboardDialogs.localizedTxType(ctx, s.transactionType);
                String dirLabel = "DEBIT".equalsIgnoreCase(s.direction)
                        ? ctx.getString(R.string.tx_dir_debit)
                        : ctx.getString(R.string.tx_dir_credit);
                String srcLabel = s.isManual()
                        ? ctx.getString(R.string.tx_source_manual)
                        : ctx.getString(R.string.tx_source_sms);
                String metaText = ctx.getString(R.string.tx_meta_fmt, txLabel, dirLabel, srcLabel);
                if (s.rawBodyCleaned) {
                    metaText = metaText + " • " + ctx.getString(R.string.tx_cleaned_tag);
                }
                h.txMeta.setText(metaText);
                h.txMeta.setTypeface(NexoraTypography.resolveUiTypeface(ctx, metaText, false));
                h.txMeta.setLetterSpacing(0f);
                h.txMeta.setTextScaleX(1f);
            }

            h.proj.setVisibility(View.VISIBLE);
            String label = stateLabel(ctx, s);
            if (s.ownershipState == Sms.OwnershipState.ASSIGNED) {
                String n = names.get(s.ownerProjectId);
                h.proj.setText(ctx.getString(R.string.sms_proj_assigned_fmt,
                        n != null ? n : ctx.getString(R.string.project_deleted_fallback), label));
            } else if (s.ownershipState == Sms.OwnershipState.AMBIGUOUS) {
                h.proj.setText(ctx.getResources().getQuantityString(
                        R.plurals.sms_proj_ambiguous_plurals, s.candidateCount, Ui.count(ctx, s.candidateCount)));
            } else if (s.ownershipState == Sms.OwnershipState.LEGACY_UNVERIFIED) {
                h.proj.setText(R.string.sms_proj_legacy_unverified);
            } else {
                h.proj.setText(R.string.sms_proj_unassigned);
            }
            h.proj.setTypeface(NexoraTypography.resolveUiTypeface(ctx, h.proj.getText(), true));
            h.proj.setLetterSpacing(0f);
            h.proj.setTextScaleX(1f);

            if (s.ownershipState != Sms.OwnershipState.ASSIGNED) {
                h.state.setText(label);
                pillColor(h.state, R.color.nx_error, R.color.nx_error_surface);
            } else if (s.lifecycle == Sms.SyncLifecycle.FAILED
                    || s.lifecycle == Sms.SyncLifecycle.BLOCKED
                    || s.lifecycle == Sms.SyncLifecycle.DELETED_PROJECT) {
                h.state.setText(label);
                pillColor(h.state, R.color.nx_error, R.color.nx_error_surface);
            } else if (s.isUsed()) {
                h.state.setText(R.string.state_used);
                pillColor(h.state, R.color.nx_mint, R.color.nx_mint_surface);
            } else if (!s.isUploaded()) {
                h.state.setText(label);
                pillColor(h.state, R.color.nx_gold, R.color.nx_gold_surface);
            } else {
                h.state.setText(R.string.state_unused);
                pillColor(h.state, R.color.nx_primary_cyan, R.color.nx_cyan_surface);
            }
            h.state.setTypeface(NexoraTypography.resolveUiTypeface(ctx, h.state.getText(), true));
            h.state.setLetterSpacing(0f);
            h.state.setTextScaleX(1f);
        }
        h.itemView.setOnClickListener(v -> {
            if (selectionMode) toggleSelection(s.id);
            else onClick.onClick(s);
        });
        h.itemView.setOnLongClickListener(v -> {
            if (!selectionMode) {
                selectionMode = true;
            }
            toggleSelection(s.id);
            return true;
        });
        GlowStyleHelper.attachPressFeedback(h.itemView);
    }
}
