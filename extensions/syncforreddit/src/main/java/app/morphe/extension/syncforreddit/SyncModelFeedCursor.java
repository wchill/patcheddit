/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.syncforreddit;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.CursorWrapper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import app.morphe.extension.shared.fixes.feed.ModelFeedFilter;
import app.morphe.extension.shared.requests.ThingMetadata;
import app.morphe.extension.shared.requests.ThingMetadataCarrier;
import app.morphe.extension.shared.settings.FeedFilterSettings;

/** Projects the visible positions of a Sync comment cursor without changing any stored rows. */
public final class SyncModelFeedCursor extends CursorWrapper {
    private static final String METADATA_COLUMN = "patcheddit_metadata";
    private final int[] positions;

    private SyncModelFeedCursor(Cursor source, ArrayList<Row> rows) {
        super(source);
        positions = new int[rows.size()];
        for (int i = 0; i < positions.length; i++) positions[i] = rows.get(i).position;
    }

    public static Cursor comments(Cursor source, Cursor previous, String focusedComment) {
        // CursorLoader may redeliver the same Cursor. Swapping in a fresh wrapper would
        // make Sync close that Cursor when it releases the old one.
        if (previous instanceof SyncModelFeedCursor && ((SyncModelFeedCursor) previous).getWrappedCursor() == source) {
            return previous;
        }
        if (source == null || source == previous || source instanceof SyncModelFeedCursor ||
                (focusedComment != null && !focusedComment.isEmpty()) ||
                source.isClosed() || FeedFilterSettings.current().isEmpty() ||
                FeedFilterSettings.current().collapsesComments()) return source;

        int metadata = source.getColumnIndex(METADATA_COLUMN);
        if (metadata < 0) return source;
        int count = source.getCount();
        if (count <= 1) return source;

        // The metadata column is what Sync's native cursor-to-model factory reads too.
        // Evaluating this projection avoids constructing every full post/comment a second time.
        int savedPosition = source.getPosition();
        ArrayList<Row> rows = new ArrayList<>(count);
        int level = source.getColumnIndex("level");
        int[] levels = level < 0 ? null : new int[count];
        try {
            for (int i = 1; i < count; i++) {
                if (!source.moveToPosition(i)) return source;
                rows.add(new Row(i, source.isNull(metadata) ? Collections.emptyMap()
                        : ThingMetadata.decode(source.getString(metadata))));
                if (levels != null) levels[i] = source.getInt(level);
            }
        } finally {
            source.moveToPosition(savedPosition);
        }
        if (!ModelFeedFilter.pruneComments(rows)) return source;
        if (levels != null) pruneUnannotatedDescendants(rows, levels);
        rows.add(0, new Row(0, Collections.emptyMap())); // Sync reads the post header from row zero.
        return new SyncModelFeedCursor(source, rows);
    }

    /** Selects branch roots for Sync's existing collapsed/childCount/childIds update. */
    public static ArrayList<Integer> collapseStarts(List<ContentValues> rows, int firstComment) {
        ArrayList<Integer> selected = new ArrayList<>();
        var rules = FeedFilterSettings.current();
        if (!rules.collapsesComments() || rules.isEmpty()) return selected;
        for (int i = firstComment; i < rows.size();) {
            ContentValues row = rows.get(i);
            String metadata = row.getAsString(METADATA_COLUMN);
            if (Integer.valueOf(0).equals(row.getAsInteger("collapsed")) &&
                    Integer.valueOf(0).equals(row.getAsInteger("childCount")) && metadata != null &&
                    ModelFeedFilter.collapseComment(new Row(i, ThingMetadata.decode(metadata)))) {
                selected.add(i);
                // Sync's native expand restores the entire saved group in one operation.
                // Never assign one descendant to two different groups.
                i = collapseEnd(rows, i);
            } else {
                i++;
            }
        }
        return selected;
    }

    public static int collapseEnd(List<ContentValues> rows, int start) {
        int level = rows.get(start).getAsInteger("level");
        int end = start + 1;
        while (end < rows.size() && rows.get(end).getAsInteger("level") > level) end++;
        return end;
    }

    private static void pruneUnannotatedDescendants(ArrayList<Row> rows, int[] levels) {
        // Sync flattens replies in depth-first order. A native "load more replies" row may
        // have no model metadata, but belongs to the branch until the next peer/ancestor.
        Iterator<Row> kept = rows.iterator();
        Row next = kept.hasNext() ? kept.next() : null;
        int hiddenLevel = Integer.MAX_VALUE;
        for (int i = 1; i < levels.length && next != null; i++) {
            int level = levels[i];
            if (level <= hiddenLevel) hiddenLevel = Integer.MAX_VALUE;
            if (i < next.position) {
                hiddenLevel = Math.min(hiddenLevel, level);
            } else {
                if (level > hiddenLevel) kept.remove();
                next = kept.hasNext() ? kept.next() : null;
            }
        }
    }

    @Override public int getCount() {
        return positions.length;
    }

    @Override public int getPosition() {
        int rawPosition = super.getPosition();
        if (rawPosition >= super.getCount()) return getCount();
        int visible = Arrays.binarySearch(positions, rawPosition);
        return visible >= 0 ? visible : -visible - 2;
    }

    @Override public boolean moveToPosition(int position) {
        if (position < 0 || position >= getCount()) {
            super.moveToPosition(position < 0 ? -1 : super.getCount());
            return false;
        }
        return super.moveToPosition(positions[position]);
    }

    @Override public boolean move(int offset) {
        return moveToPosition(getPosition() + offset);
    }

    @Override public boolean moveToFirst() {
        return moveToPosition(0);
    }

    @Override public boolean moveToLast() {
        return moveToPosition(getCount() - 1);
    }

    @Override public boolean moveToNext() {
        return move(1);
    }

    @Override public boolean moveToPrevious() {
        return move(-1);
    }

    @Override public boolean isFirst() {
        return getCount() != 0 && super.getPosition() == positions[0];
    }

    @Override public boolean isLast() {
        return getCount() != 0 && super.getPosition() == positions[getCount() - 1];
    }

    @Override public boolean isBeforeFirst() {
        return getCount() == 0 || getPosition() < 0;
    }

    @Override public boolean isAfterLast() {
        return getCount() == 0 || getPosition() >= getCount();
    }

    private static final class Row implements ThingMetadataCarrier {
        private final int position;
        private final Map<String, Object> metadata;

        Row(int position, Map<String, Object> metadata) {
            this.position = position;
            this.metadata = metadata;
        }

        @Override public Map<String, Object> getPatchedditMetadata() {
            return metadata;
        }
    }
}
