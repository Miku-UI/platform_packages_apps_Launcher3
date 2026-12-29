/*
 * Copyright (C) 2026 Miku UI
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.dragndrop;

import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.Nullable;

import com.android.launcher3.CellLayout;
import com.android.launcher3.FreeIconTransformHost;
import com.android.launcher3.Hotseat;
import com.android.launcher3.ShortcutAndWidgetContainer;
import com.android.launcher3.Workspace;
import com.android.launcher3.WorkspaceFreeMode;
import com.android.launcher3.celllayout.CellLayoutLayoutParams;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.views.ActivityContext;
import com.android.launcher3.views.BaseDragLayer;

/**
 * Per-drag-controller session that temporarily hosts a scaled or rotated workspace icon on the
 * {@link BaseDragLayer} while dragging, so page snaps do not scroll it out of sight and a bitmap
 * stand-in does not clip it.
 */
public final class FreeModeDragSession {

    @Nullable private View mDragView;
    @Nullable private ShortcutAndWidgetContainer mParent;
    private int mIndex = -1;
    @Nullable private CellLayoutLayoutParams mLp;
    private float mBaseTx;
    private float mBaseTy;
    private int mOriginX;
    private int mOriginY;
    private float mScreenX;
    private float mScreenY;

    public boolean isActiveFor(@Nullable View view) {
        return view != null && view == mDragView;
    }

    public void begin(@Nullable View view, int dragLayerX, int dragLayerY) {
        if (!(view instanceof FreeIconTransformHost)
                || !WorkspaceFreeMode.viewIsTransformed(view)
                || mDragView != null) {
            return;
        }
        if (!(view.getParent() instanceof ShortcutAndWidgetContainer parent)
                || !(view.getLayoutParams() instanceof CellLayoutLayoutParams lp)) {
            return;
        }
        int width = Math.max(1, view.getWidth() > 0 ? view.getWidth() : view.getMeasuredWidth());
        int height = Math.max(1,
                view.getHeight() > 0 ? view.getHeight() : view.getMeasuredHeight());
        BaseDragLayer<?> layer = ActivityContext.lookupContext(view.getContext()).getDragLayer();
        float[] origin = new float[] {view.getX(), view.getY()};
        layer.getDescendantCoordRelativeToSelf(parent, origin);

        mDragView = view;
        mParent = parent;
        mIndex = parent.indexOfChild(view);
        mLp = lp;
        mBaseTx = view.getTranslationX();
        mBaseTy = view.getTranslationY();
        mOriginX = dragLayerX;
        mOriginY = dragLayerY;
        mScreenX = origin[0];
        mScreenY = origin[1];

        parent.removeView(view);
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        BaseDragLayer.LayoutParams dlp = new BaseDragLayer.LayoutParams(width, height);
        dlp.ignoreInsets = true;
        dlp.customPosition = true;
        dlp.width = width;
        dlp.height = height;
        moveOnDragLayer(view, layer, dlp, Math.round(mScreenX), Math.round(mScreenY));
    }

    public void follow(@Nullable View view, int dragLayerX, int dragLayerY) {
        if (view == null || view != mDragView
                || !(view.getLayoutParams() instanceof BaseDragLayer.LayoutParams dlp)) {
            return;
        }
        int x = Math.round(mScreenX + (dragLayerX - mOriginX));
        int y = Math.round(mScreenY + (dragLayerY - mOriginY));
        BaseDragLayer<?> layer = ActivityContext.lookupContext(view.getContext()).getDragLayer();
        moveOnDragLayer(view, layer, dlp, x, y);
    }

    /**
     * Drop landed on {@code target}. Reattaches the view to that page at the finger's position
     * and writes {@code freeX}/{@code freeY}.
     */
    public boolean place(@Nullable View view, @Nullable CellLayout target,
            @Nullable ItemInfo info, int screenId) {
        if (view == null || view != mDragView || target == null || target instanceof Hotseat) {
            return false;
        }
        CellLayoutLayoutParams lp = mLp;
        clear();
        ShortcutAndWidgetContainer container = target.getShortcutsAndWidgets();
        BaseDragLayer<?> layer = ActivityContext.lookupContext(view.getContext()).getDragLayer();
        float[] local = new float[] {view.getX(), view.getY()};
        layer.mapCoordInSelfToDescendant(container, local);
        // A snap still in progress leaves the page short of its resting scroll. Keep the
        // icon where it looks now, once that scroll finishes.
        if (target.getParent() instanceof Workspace<?> workspace) {
            int index = workspace.indexOfChild(target);
            if (index >= 0) {
                local[0] += workspace.getScrollForPage(index) - workspace.getScrollX();
            }
        }
        attachToContainer(view, container, lp, -1);
        WorkspaceFreeMode.writeFreePosition(info, view, container, target,
                Math.round(local[0]), Math.round(local[1]), screenId);
        container.measureChild(view);
        container.layoutChild(view);
        return true;
    }

    /** Restores {@code view} back to its original workspace page without committing a move. */
    public boolean cancel(@Nullable View view) {
        if (view == null || view != mDragView) {
            return false;
        }
        ShortcutAndWidgetContainer parent = mParent;
        CellLayoutLayoutParams lp = mLp;
        int index = mIndex;
        float baseTx = mBaseTx;
        float baseTy = mBaseTy;
        clear();
        if (parent == null) {
            if (view.getParent() instanceof ViewGroup vg) {
                vg.removeView(view);
            }
            return false;
        }
        attachToContainer(view, parent, lp, index);
        view.setTranslationX(baseTx);
        view.setTranslationY(baseTy);
        parent.measureChild(view);
        parent.layoutChild(view);
        return true;
    }

    /** Ensures no hosted view remains on the drag layer after any drag session ends. */
    public void cancelActive() {
        if (mDragView != null) {
            cancel(mDragView);
        }
    }

    private void clear() {
        mDragView = null;
        mParent = null;
        mLp = null;
        mIndex = -1;
    }

    private static void moveOnDragLayer(View view, BaseDragLayer<?> layer,
            BaseDragLayer.LayoutParams lp, int x, int y) {
        lp.x = x;
        lp.y = y;
        if (view.getParent() != layer) {
            layer.addView(view, lp);
        }
        int width = Math.max(1, lp.width);
        int height = Math.max(1, lp.height);
        view.layout(x, y, x + width, y + height);
    }

    private static void attachToContainer(View view, ShortcutAndWidgetContainer container,
            @Nullable CellLayoutLayoutParams lp, int index) {
        if (view.getParent() instanceof ViewGroup parent) {
            parent.removeView(view);
        }
        view.setTranslationX(0f);
        view.setTranslationY(0f);
        if (lp != null) {
            view.setLayoutParams(lp);
        }
        int at = index;
        if (at < 0 || at > container.getChildCount()) {
            at = container.getChildCount();
        }
        if (lp != null) {
            container.addView(view, at, lp);
        } else {
            container.addView(view, at);
        }
    }
}
