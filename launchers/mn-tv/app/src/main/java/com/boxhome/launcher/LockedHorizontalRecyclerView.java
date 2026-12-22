package com.boxhome.launcher;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

/**
 * Horizontal RecyclerView that strictly locks LEFT/RIGHT D-pad navigation inside the same row,
 * pre-lays out neighboring off-screen cards, and prevents FocusFinder from jumping up/out
 * after rapid clicks or at row edges.
 */
final class LockedHorizontalRecyclerView extends RecyclerView {

    LockedHorizontalRecyclerView(Context context) {
        super(context);
        LinearLayoutManager lm = new LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false) {
            @Override
            protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state,
                                                     @NonNull int[] extraLayoutSpace) {
                int extra = Math.max(500, getWidth() / 2);
                extraLayoutSpace[0] = extra;
                extraLayoutSpace[1] = extra;
            }

            @Override
            public View onInterceptFocusSearch(@NonNull View focused, int direction) {
                if (direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT) {
                    View handled = handleHorizontalFocus(focused, direction);
                    if (handled != null) return handled;
                }
                return super.onInterceptFocusSearch(focused, direction);
            }
        };
        lm.setInitialPrefetchItemCount(8);
        setLayoutManager(lm);
        setItemViewCacheSize(16);
        setHasFixedSize(false);
        setClipChildren(false);
        setClipToPadding(false);
        setItemAnimator(null);
        setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
    }

    @Override
    public View focusSearch(View focused, int direction) {
        if (direction == FOCUS_LEFT || direction == FOCUS_RIGHT) {
            View handled = handleHorizontalFocus(focused, direction);
            if (handled != null) return handled;
        }
        return super.focusSearch(focused, direction);
    }

    private View handleHorizontalFocus(View focused, int direction) {
        Adapter<?> adapter = getAdapter();
        if (adapter == null || adapter.getItemCount() == 0) return focused;
        int count = adapter.getItemCount();

        View child = findContainingItemView(focused);
        int curPos = (child != null) ? getChildAdapterPosition(child) : NO_POSITION;
        if (curPos == NO_POSITION) return focused;

        int targetPos = (direction == FOCUS_RIGHT) ? (curPos + 1) : (curPos - 1);
        if (targetPos < 0 || targetPos >= count) {
            // Clamp strictly at row ends — NEVER escape upward/downward on Left/Right!
            return focused;
        }

        ViewHolder nextVh = findViewHolderForAdapterPosition(targetPos);
        if (nextVh != null && nextVh.itemView != null) {
            smoothScrollToPosition(targetPos);
            return nextVh.itemView;
        }

        // Off-screen item not yet attached: scroll immediately and focus once attached
        scrollToPosition(targetPos);
        post(() -> {
            ViewHolder vh = findViewHolderForAdapterPosition(targetPos);
            if (vh != null && vh.itemView != null) vh.itemView.requestFocus();
        });
        return focused;
    }
}
