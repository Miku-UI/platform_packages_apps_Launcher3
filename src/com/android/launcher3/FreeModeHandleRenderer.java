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

package com.android.launcher3;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.android.launcher3.util.Themes;

/**
 * Shared handle paints and reset-glyph drawing for free-mode icon and widget transform overlays.
 */
public final class FreeModeHandleRenderer {

    private final Paint mHandleFill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandleStroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mResetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mResetArrow = new Path();
    private final RectF mResetArc = new RectF();
    private final float mHandleRadius;
    private final float mHandleTouchRadius;

    public FreeModeHandleRenderer(Context context) {
        mHandleRadius = Utilities.dpToPx(9);
        // Big enough to grab, small enough that the frame interior still moves the item.
        mHandleTouchRadius = Utilities.dpToPx(28);

        int accent = Themes.getAttrColor(context, R.attr.workspaceAccentColor);
        float stroke = Utilities.dpToPx(2);
        mHandleFill.setStyle(Paint.Style.FILL);
        mHandleFill.setColor(0xFFFFFFFF);
        mHandleStroke.setStyle(Paint.Style.STROKE);
        mHandleStroke.setStrokeWidth(stroke);
        mHandleStroke.setColor(accent);
        mResetPaint.setStyle(Paint.Style.STROKE);
        mResetPaint.setStrokeWidth(Utilities.dpToPx(1.7f));
        mResetPaint.setStrokeCap(Paint.Cap.ROUND);
        mResetPaint.setStrokeJoin(Paint.Join.ROUND);
        // Accent on the white handle is too faint to read as a refresh mark.
        mResetPaint.setColor(0xFF1B1B1F);
    }

    public float getHandleRadius() {
        return mHandleRadius;
    }

    public float getHandleTouchRadius() {
        return mHandleTouchRadius;
    }

    public void drawHandle(Canvas canvas, float x, float y, boolean isReset,
            float counterRotationDegrees) {
        canvas.drawCircle(x, y, mHandleRadius, mHandleFill);
        canvas.drawCircle(x, y, mHandleRadius, mHandleStroke);
        if (isReset) {
            drawResetGlyph(canvas, x, y, counterRotationDegrees);
        }
    }

    /** Refresh mark, kept upright on screen while the host item is rotated. */
    private void drawResetGlyph(Canvas canvas, float x, float y, float counterRotationDegrees) {
        canvas.save();
        canvas.translate(x, y);
        canvas.rotate(counterRotationDegrees);
        float radius = mHandleRadius * 0.52f;
        mResetArc.set(-radius, -radius, radius, radius);
        canvas.drawArc(mResetArc, 40f, 280f, false, mResetPaint);
        double end = Math.toRadians(40f + 280f);
        float ex = radius * (float) Math.cos(end);
        float ey = radius * (float) Math.sin(end);
        float tx = -(float) Math.sin(end);
        float ty = (float) Math.cos(end);
        float head = mHandleRadius * 0.34f;
        mResetArrow.rewind();
        mResetArrow.moveTo(ex + tx * head, ey + ty * head);
        mResetArrow.lineTo(ex - ty * head * 0.72f, ey + tx * head * 0.72f);
        mResetArrow.lineTo(ex + ty * head * 0.72f, ey - tx * head * 0.72f);
        mResetArrow.close();
        mResetPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(mResetArrow, mResetPaint);
        mResetPaint.setStyle(Paint.Style.STROKE);
        canvas.restore();
    }
}
