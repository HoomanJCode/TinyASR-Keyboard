package io.github.hoomanjcode.tinyasrkeyboard;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.function.Predicate;

/** A decoration in the input view's overlay, with no layout, focus, or touch target of its own. */
final class KeyPreview {
    static final String ENABLED = "keyPressPreview";
    static final Object CHARACTER = new Object();

    private final ViewGroup root;
    private final Predicate<View> character;
    private final Bubble bubble;
    private TextView key;
    private int pointer = MotionEvent.INVALID_POINTER_ID;

    KeyPreview(ViewGroup root, Predicate<View> character) {
        this.root = root;
        this.character = character;
        bubble = new Bubble(root.getResources().getDisplayMetrics().density,
                root.getResources().getDisplayMetrics().scaledDensity);
    }

    void observe(MotionEvent event, boolean allowed, int fill, int ink, int edge) {
        if (!allowed) {
            clear();
            return;
        }
        int action = event.getActionMasked();
        int index = event.getActionIndex();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            clear();
            float x = event.getX(index), y = event.getY(index);
            TextView pressed = find(root, x, y);
            if (pressed == null) return;
            Rect cell = new Rect();
            pressed.getDrawingRect(cell);
            root.offsetDescendantRectToMyCoords(pressed, cell);
            if (!bubble.place(root, cell, pressed, fill, ink, edge)) return;
            key = pressed;
            pointer = event.getPointerId(index);
            root.getOverlay().add(bubble);
        } else if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(index) == pointer) {
            clear();
        } else if (key != null && action == MotionEvent.ACTION_MOVE) {
            int active = event.findPointerIndex(pointer);
            Rect cell = new Rect();
            key.getDrawingRect(cell);
            root.offsetDescendantRectToMyCoords(key, cell);
            int slop = ViewConfiguration.get(root.getContext()).getScaledTouchSlop();
            cell.inset(-slop, -slop);
            if (active < 0 || !cell.contains((int) event.getX(active), (int) event.getY(active))) clear();
        }
    }

    void clear() {
        if (key == null) return;
        key = null;
        pointer = MotionEvent.INVALID_POINTER_ID;
        root.getOverlay().remove(bubble);
        bubble.label = null;
    }

    private TextView find(View view, float x, float y) {
        if (view.getVisibility() != View.VISIBLE || !view.isEnabled()
                || x < 0 || y < 0 || x >= view.getWidth() || y >= view.getHeight()) return null;
        if (view instanceof TextView && character.test(view)) return (TextView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                TextView found = find(child, x - child.getLeft() + group.getScrollX(),
                        y - child.getTop() + group.getScrollY());
                if (found != null) return found;
            }
        }
        return null;
    }

    private static final class Bubble extends Drawable {
        final float density;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        final Path tip = new Path();
        StaticLayout label;
        int background, outline, center, bodyBottom;

        Bubble(float density, float scaledDensity) {
            this.density = density;
            text.setTextSize(Math.min(31 * scaledDensity, 36 * density));
            text.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        }

        boolean place(View root, Rect cell, TextView key, int fill, int ink, int edge) {
            CharSequence glyph = key.getText();
            if (glyph.length() == 0) return false;
            int height = dp(40);
            int point = dp(5);
            int width = Math.min(dp(66), Math.max(dp(44), (int) Math.ceil(Layout.getDesiredWidth(glyph, text)) + dp(16)));
            int inset = dp(2);
            int leftEdge = root.getPaddingLeft() + inset, rightEdge = root.getWidth() - root.getPaddingRight() - inset;
            if (rightEdge - leftEdge < width) return false;
            center = cell.left + key.getPaddingLeft()
                    + (cell.width() - key.getPaddingLeft() - key.getPaddingRight()) / 2;
            int left = Math.max(leftEdge, Math.min(center - width / 2, rightEdge - width));
            int bottom = cell.top + inset;
            if (bottom < height + point + inset) return false;
            setBounds(left, bottom - height - point, left + width, bottom);
            bodyBottom = height;
            background = fill;
            outline = edge;
            text.setColor(ink);
            label = StaticLayout.Builder.obtain(glyph, 0, glyph.length(), text, width)
                    .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).setMaxLines(1)
                    .setEllipsize(android.text.TextUtils.TruncateAt.END).build();
            return true;
        }

        private int dp(int value) { return Math.round(value * density); }

        @Override public void draw(Canvas canvas) {
            if (label == null) return;
            Rect bounds = getBounds();
            int save = canvas.save();
            canvas.translate(bounds.left, bounds.top);
            paint.setColor(outline);
            canvas.drawRoundRect(0, 0, bounds.width(), bodyBottom, dp(9), dp(9), paint);
            paint.setColor(background);
            int line = dp(1);
            canvas.drawRoundRect(line, line, bounds.width() - line, bodyBottom - line, dp(8), dp(8), paint);
            float tipX = Math.max(dp(10), Math.min(center - bounds.left, bounds.width() - dp(10)));
            tip.rewind();
            tip.moveTo(tipX - dp(4), bodyBottom - line * 2);
            tip.lineTo(tipX, bounds.height());
            tip.lineTo(tipX + dp(4), bodyBottom - line * 2);
            tip.close();
            canvas.drawPath(tip, paint);
            canvas.translate(0, (bodyBottom - label.getHeight()) / 2f);
            label.draw(canvas);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
