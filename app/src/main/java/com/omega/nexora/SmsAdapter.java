package com.omega.nexora;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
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

    static String stateLabel(int st) {
        switch (st) {
            case 0: return "আপলোড বাকি";
            case 1: return "অব্যবহৃত";
            case 2: return "ব্যবহৃত";
            default: return "অন্য প্রজেক্টে ব্যবহৃত";
        }
    }

    private static void pillText(TextView tv, String fg, String bg) {
        tv.setTextColor(android.graphics.Color.parseColor(fg));
        tv.setBackground(null);
        tv.setPadding(0, 0, 0, 0);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        final Sms s = items.get(position);
        String mn = Ui.methodName(s.method);
        h.methodName.setText(mn);
        h.method.setText(mn.isEmpty() ? "" : mn.substring(0, 1).toUpperCase());
        android.graphics.drawable.GradientDrawable circle = new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        circle.setColor(android.graphics.Color.parseColor(Ui.methodColor(s.method)));
        h.method.setBackground(circle);
        h.method.setPadding(0, 0, 0, 0);
        h.time.setText(Ui.time(s.time));

        if (s.isPayment()) {
            h.amount.setText("৳ " + Ui.money(s.amount));
            h.trx.setText("TrxID: " + s.trx);
            h.proj.setVisibility(View.VISIBLE);
            if (s.targets.isEmpty()) {
                h.proj.setText("কোনো প্রজেক্টের ফিল্টারে মেলেনি");
            } else {
                StringBuilder sb = new StringBuilder();
                for (Map.Entry<String, Integer> e : s.targets.entrySet()) {
                    if (sb.length() > 0) sb.append("\n");
                    String n = names.get(e.getKey());
                    sb.append(n != null ? n : "মুছে ফেলা প্রজেক্ট").append(": ").append(stateLabel(e.getValue()));
                }
                h.proj.setText(sb.toString());
            }
            if (s.targets.isEmpty()) {
                h.state.setText("প্রজেক্ট মেলেনি");
                pillText(h.state, "#C93400", "#FFEFD6");
            } else if (s.isUsed()) {
                h.state.setText("ব্যবহৃত");
                pillText(h.state, "#248A3D", "#DFF7E6");
            } else if (!s.isUploaded()) {
                h.state.setText("আপলোড বাকি");
                pillText(h.state, "#C93400", "#FFEFD6");
            } else {
                h.state.setText("অব্যবহৃত");
                pillText(h.state, "#22D3EE", "#E5F0FF");
            }
        }
        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onClick.onClick(s); }
        });
    }
}
