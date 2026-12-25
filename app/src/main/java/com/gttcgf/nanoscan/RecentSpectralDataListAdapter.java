package com.gttcgf.nanoscan;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.gttcgf.nanoscan.databinding.CardLayoutForSpectralBinding;
import com.gttcgf.nanoscan.screening.SpectrumRecord;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

final class RecentSpectralDataListAdapter extends RecyclerView.Adapter<RecentSpectralDataListAdapter.Holder> {
    private List<SpectrumRecord> records = Collections.emptyList();
    private final Consumer<SpectrumRecord> preview;
    private final Consumer<SpectrumRecord> predict;
    private final Consumer<SpectrumRecord> remove;

    RecentSpectralDataListAdapter(Consumer<SpectrumRecord> preview, Consumer<SpectrumRecord> predict,
                                  Consumer<SpectrumRecord> remove) {
        this.preview = preview;
        this.predict = predict;
        this.remove = remove;
    }

    void submit(List<SpectrumRecord> next) {
        records = next;
        notifyDataSetChanged();
    }

    @Override public int getItemCount() { return records.size(); }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
        return new Holder(CardLayoutForSpectralBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        SpectrumRecord row = records.get(position);
        CardLayoutForSpectralBinding card = holder.card;
        card.title.setText(row.name);
        card.date.setText(row.date);
        card.detail.setText(row.detail);
        if (row.summary.isEmpty()) card.summary.setText(R.string.library_unnamed);
        else card.summary.setText(row.summary);
        // Quick archives already run the current model when the card is opened.
        card.recordPredict.setVisibility(row.isQuick() ? View.GONE : View.VISIBLE);
        card.recordPredict.setContentDescription(card.getRoot().getContext()
                .getString(R.string.library_predict_record, row.name));
        card.recordPredict.setOnClickListener(v -> predict.accept(row));
        // A query may change while the confirmation dialog is open. Keep the record, not its position.
        holder.itemView.setOnClickListener(view -> preview.accept(row));
        holder.itemView.setOnLongClickListener(view -> {
            remove.accept(row);
            return true;
        });
    }

    static class Holder extends RecyclerView.ViewHolder {
        final CardLayoutForSpectralBinding card;
        Holder(CardLayoutForSpectralBinding card) {
            super(card.getRoot());
            this.card = card;
        }
    }
}
