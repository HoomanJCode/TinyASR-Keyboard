package io.github.hoomanjcode.tinyasrkeyboard;

import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import java.util.ArrayList;
import java.util.function.Consumer;

/** Temporary character actions in a separate window. Never changes the underlying key grid. */
final class AlternateKeys {
    final View anchor;
    final PopupWindow window;
    final LinearLayout content;

    private final ArrayList<Button> choices = new ArrayList<>();
    private final Rect frame = new Rect();
    private final int[] location = new int[2];
    private final int width, height, padding;
    private final boolean rtl;
    private boolean sliding;

    AlternateKeys(View anchor, String variants, boolean rtl, int cell, int padding,
                  Drawable surface, int keyColor, int highlight, int ink, Consumer<String> choose) {
        this.anchor = anchor;
        this.padding = padding;
        this.rtl = rtl;
        anchor.getWindowVisibleDisplayFrame(frame);
        int[] letters = variants.codePoints().distinct().toArray();
        int columns = Math.max(1, Math.min(letters.length, (frame.width() - 2 * padding) / cell));
        width = columns * cell + 2 * padding;
        height = ((letters.length + columns - 1) / columns) * cell + 2 * padding;

        content = new LinearLayout(anchor.getContext());
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(rtl ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        content.setPadding(padding,padding,padding,padding);
        content.setBackground(surface);
        content.setAccessibilityPaneTitle("Alternate characters");
        window = new PopupWindow(content,width,height,false);
        window.setBackgroundDrawable(new ColorDrawable(android.graphics.Color.TRANSPARENT));
        window.setOutsideTouchable(true);
        window.setTouchModal(false);
        window.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        window.setIsLaidOutInScreen(true);
        window.setElevation(padding);

        // Start with the row nearest the held key, so the preferred variant is always close.
        LinearLayout row = null;
        for (int i = 0; i < letters.length; i++) {
            if (i % columns == 0) {
                row = new LinearLayout(anchor.getContext());
                content.addView(row,0);
            }
            int cp = letters[i];
            String value = new String(Character.toChars(cp));
            boolean combining = Character.getType(cp) == Character.NON_SPACING_MARK;
            String label = combining ? "\u25cc" + value : value;
            Button button = new Button(anchor.getContext());
            button.setAllCaps(false);
            button.setText(label);
            button.setContentDescription(cp == 0x0654 ? "Hamza above" : label);
            button.setTextColor(ink);
            button.setTextSize(21);
            button.setPadding(0,0,0,0);
            ColorStateList fill = new ColorStateList(
                    new int[][] {{android.R.attr.state_selected}, {}},new int[] {highlight,keyColor});
            ColorDrawable face = new ColorDrawable(keyColor);
            face.setTintList(fill);
            button.setBackground(new RippleDrawable(ColorStateList.valueOf(highlight),face,null));
            button.setOnClickListener(view -> {
                if (!window.isShowing()) return;
                dismiss();
                choose.accept(value);
            });
            row.addView(button,new LinearLayout.LayoutParams(cell,cell));
            choices.add(button);
        }
    }

    boolean show() {
        if (!anchor.isAttachedToWindow() || frame.width() < width || frame.height() < height)
            return false;
        anchor.getLocationOnScreen(location);
        int center = location[0] + anchor.getWidth() / 2;
        int halfCell = choices.get(0).getLayoutParams().width / 2;
        int left = rtl ? center - width + padding + halfCell : center - padding - halfCell;
        int x = Math.max(frame.left,Math.min(left,frame.right - width));
        int y = Math.max(frame.top,Math.min(location[1] - height,frame.bottom - height));
        try {
            window.showAtLocation(anchor,Gravity.TOP | Gravity.LEFT,x,y);
            return true;
        } catch (WindowManager.BadTokenException | IllegalStateException closed) {
            dismiss();
            return false;
        }
    }

    void track(float x,float y,boolean moved,boolean released) {
        sliding |= moved;
        Button hit = null;
        for (Button button : choices) {
            button.getLocationOnScreen(location);
            boolean inside = x >= location[0] && x < location[0] + button.getWidth()
                    && y >= location[1] && y < location[1] + button.getHeight();
            button.setSelected(inside);
            if (inside) hit = button;
        }
        if (released && sliding) {
            if (hit == null) dismiss();
            else hit.performClick();
        }
        // A stationary hold can be followed by an explicit tap on a variant.
    }

    void dismiss() {
        if (window.isShowing()) window.dismiss();
    }
}
