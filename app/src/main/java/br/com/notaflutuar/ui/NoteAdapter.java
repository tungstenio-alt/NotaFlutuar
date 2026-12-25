package br.com.notaflutuar.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import br.com.notaflutuar.R;
import br.com.notaflutuar.data.Note;

/**
 * Adapter minimalista em preto puro e branco para a lista local de notas.
 */
public class NoteAdapter extends BaseAdapter {

    public interface OnFloatClickListener {
        void onFloatClick(Note note);
    }

    private final Context context;
    private final LayoutInflater inflater;
    private final List<Note> notes = new ArrayList<>();
    private final OnFloatClickListener floatClickListener;
    private long activeFloatingNoteId = -1L;
    private boolean serviceRunning = false;

    public NoteAdapter(Context context, OnFloatClickListener floatClickListener) {
        this.context = context;
        this.inflater = LayoutInflater.from(context);
        this.floatClickListener = floatClickListener;
    }

    public void submitList(List<Note> items, long activeFloatingNoteId, boolean serviceRunning) {
        this.notes.clear();
        if (items != null) {
            this.notes.addAll(items);
        }
        this.activeFloatingNoteId = activeFloatingNoteId;
        this.serviceRunning = serviceRunning;
        notifyDataSetChanged();
    }

    @Override
    public int getCount() {
        return notes.size();
    }

    @Override
    public Note getItem(int position) {
        return notes.get(position);
    }

    @Override
    public long getItemId(int position) {
        return notes.get(position).id;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder h;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_note, parent, false);
            h = new ViewHolder();
            h.root = convertView.findViewById(R.id.noteCardRoot);
            h.ivPin = convertView.findViewById(R.id.ivPinIndicator);
            h.tvTitle = convertView.findViewById(R.id.tvNoteTitle);
            h.tvPreview = convertView.findViewById(R.id.tvNotePreview);
            h.tvMeta = convertView.findViewById(R.id.tvNoteMeta);
            h.tvFloatingBadge = convertView.findViewById(R.id.tvFloatingBadge);
            h.btnFloat = convertView.findViewById(R.id.btnFloatItem);
            convertView.setTag(h);
        } else {
            h = (ViewHolder) convertView.getTag();
        }

        final Note note = notes.get(position);
        boolean isFloating = serviceRunning && note.id == activeFloatingNoteId;

        h.root.setBackgroundResource(isFloating ? R.drawable.bg_card_active : R.drawable.bg_card);
        h.ivPin.setVisibility(note.pinned ? View.VISIBLE : View.GONE);
        h.tvTitle.setText(note.getDisplayTitle(context));

        String preview = note.content == null ? "" : note.content.trim().replace('\n', ' ');
        if (preview.isEmpty()) {
            h.tvPreview.setVisibility(View.GONE);
        } else {
            h.tvPreview.setVisibility(View.VISIBLE);
            h.tvPreview.setText(preview);
        }

        int charCount = note.content == null ? 0 : note.content.length();
        String meta = FormatUtil.relativeTime(context, note.updatedAt)
                + " • " + context.getString(R.string.chars_short, charCount);
        h.tvMeta.setText(meta);
        h.tvFloatingBadge.setVisibility(isFloating ? View.VISIBLE : View.GONE);

        h.btnFloat.setOnClickListener(v -> {
            if (floatClickListener != null) {
                floatClickListener.onFloatClick(note);
            }
        });

        return convertView;
    }

    private static class ViewHolder {
        View root;
        ImageView ivPin;
        TextView tvTitle;
        TextView tvPreview;
        TextView tvMeta;
        TextView tvFloatingBadge;
        ImageButton btnFloat;
    }
}
