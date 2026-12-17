package com.omega.nexora;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class SmsAdapter extends RecyclerView.Adapter<SmsAdapter.VH> {

    public interface OnClick { void onClick(Sms s); }

    private List<Sms> items = new ArrayList<>();
    private Map<String, String> names = Collections.emptyMap();
    private final OnClick onClick;

    public SmsAdapter(OnClick onClick) { this.onClick = onClick; }

    public void setNames(Map<String, String> n) { names = n; }

    public void submit(List<Sms> list) { items = list; notifyDataSetChanged(); }

    static class VH extends RecyclerView.ViewHolder {
        final TextView method, methodName, amount, trx, proj, time, state;
        VH(View v) {
            super(v);
            method = v.findViewById(R.id.tvMethod);
            amount = v.findViewById(R.id.tvAmount);
            trx = v.findViewById(R.id.tvTrx);
            methodName = v.findViewById(R.id.tvMethodName);
            proj = v.findViewById(R.id.tvProjects);
            time = v.findViewById(R.id.tvTime);
            state = v.findViewById(R.id.tvState);
        }
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_sms, parent, false));
    }

    @Override
    public int getItemCount() { return items.size(); }

    static String stateLabel(Context ctx, Sms s) {
        if (s.ownershipState == Sms.OwnershipState.UNASSIGNED) return ctx.getString(R.string.state_unassigned);
        if (s.ownershipState == Sms.OwnershipState.AMBIGUOUS) return ctx.getString(R.string.state_ambiguous);
        if (s.ownershipState == Sms.OwnershipState.LEGACY_UNVERIFIED) return ctx.getString(R.string.state_legacy_unverified);
        switch (s.syncState) {
            case Sms.SYNC_PENDING: return ctx.getString(R.string.state_pending_upload);
            case Sms.SYNC_UPLOADED: return ctx.getString(R.string.state_unused);
            case Sms.SYNC_USED: return ctx.getString(R.string.state_used);
            case Sms.SYNC_AUTH_BLOCKED: return ctx.getString(R.string.state_auth_blocked);
            default: return ctx.getString(R.string.state_upload_disabled);
        }
    }

    private static void pillColor(TextView tv, @ColorRes int fgRes) {
        tv.setTextColor(ContextCompat.getColor(tv.getContext(), fgRes));
        tv.setBackground(null);
        tv.setPadding(0, 0, 0, 0);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        final Sms s = items.get(position);
        final Context ctx = h.itemView.getContext();
        String mn = Ui.methodName(s.method);
        h.methodName.setText(mn);
        h.method.setText(mn.isEmpty() ? "" : mn.substring(0, 1).toUpperCase(Locale.ROOT));
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.parseColor(Ui.methodColor(s.method)));
        h.method.setBackground(circle);
        h.method.setPadding(0, 0, 0, 0);
        h.time.setText(Ui.ltr(ctx, Ui.time(ctx, s.time)));

        if (s.isPayment()) {
            h.amount.setText(Ui.ltr(ctx, ctx.getString(R.string.currency_amount_fmt, Ui.money(ctx, s.amount))));
            h.trx.setText(ctx.getString(R.string.sms_trx_fmt, Ui.ltr(ctx, s.trx)));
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

            if (s.ownershipState != Sms.OwnershipState.ASSIGNED) {
                h.state.setText(label);
                pillColor(h.state, R.color.nx_error);
            } else if (s.isUsed()) {
                h.state.setText(R.string.state_used);
                pillColor(h.state, R.color.nx_mint);
            } else if (!s.isUploaded()) {
                h.state.setText(R.string.state_pending_upload);
                pillColor(h.state, R.color.nx_gold);
            } else {
                h.state.setText(R.string.state_unused);
                pillColor(h.state, R.color.nx_primary_cyan);
            }
        }
        h.itemView.setOnClickListener(v -> onClick.onClick(s));
    }
}
