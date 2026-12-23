package com.gttcgf.nanoscan.screening;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Shared typography, colour and spacing for the data-driven result rows. */
final class ScreenViews {
    static final int INK = 0xff142c4b, SUB = 0xff556b86, BLUE = 0xff185ac4, PALE = 0xffeaf2ff;
    static final int GREEN = 0xff007564, MINT = 0xffddf6ee, AMBER = 0xff995309, SAND = 0xfffff2da;
    static final int WHITE = 0xffffffff, DIVIDER = 0xffe5edf7;
    final Context context;

    ScreenViews(Context context) { this.context = context; }

    int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }

    GradientDrawable fill(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    void touch(View v, int color, int radius, View.OnClickListener listener) {
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24185ac4), fill(color, radius), null));
        v.setOnClickListener(listener);
        v.setFocusable(true);
        v.setMinimumHeight(dp(48));
    }

    LinearLayout group(boolean horizontal) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (horizontal) box.setGravity(Gravity.CENTER_VERTICAL);
        return box;
    }

    LinearLayout card(LinearLayout parent) {
        LinearLayout box = group(false);
        box.setPadding(dp(17), dp(16), dp(17), dp(16));
        box.setBackground(fill(WHITE, 18));
        box.setElevation(dp(1));
        add(parent, box, parent.getChildCount() == 0 ? 0 : 14);
        return box;
    }

    TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(context);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setLineSpacing(dp(2), 1);
        t.setIncludeFontPadding(false);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    TextView tag(String value, int color, int background) {
        TextView t = text(value, 12, color, true);
        t.setPadding(dp(8), dp(4), dp(8), dp(4));
        t.setBackground(fill(background, 7));
        t.setGravity(Gravity.CENTER);
        return t;
    }

    MaterialButton button(String label, boolean primary, View.OnClickListener click) {
        MaterialButton b = new MaterialButton(context);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setTextColor(primary ? WHITE : BLUE);
        b.setBackgroundTintList(ColorStateList.valueOf(primary ? BLUE : PALE));
        b.setCornerRadius(dp(14));
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setMinimumHeight(dp(48));
        b.setMinHeight(dp(48));
        b.setPadding(dp(10), dp(10), dp(10), dp(10));
        b.setElevation(0);
        b.setStateListAnimator(null);
        b.setOnClickListener(click);
        return b;
    }

    void add(LinearLayout parent, View v, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        p.topMargin = dp(top);
        parent.addView(v, p);
    }

    void flex(LinearLayout row, View v, int gap) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        p.setMarginStart(dp(gap));
        row.addView(v, p);
    }

    void line(LinearLayout parent, int gap) {
        View v = new View(context);
        v.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
        p.topMargin = dp(gap);
        parent.addView(v, p);
    }
}
