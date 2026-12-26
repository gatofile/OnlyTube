package app.tubeonly;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Shared OnlyTube card treatment; preserves Android dialog focus, scrolling and actions. */
final class TubeDialog {
    static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
    static GradientDrawable shape(Context c, int color, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(c,radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(c,1),stroke);
        return shape;
    }
    static RippleDrawable action(Context c, boolean primary) {
        return new RippleDrawable(ColorStateList.valueOf(0x33ffffff),
            shape(c,primary ? Theme.button : Theme.secondary, primary ? Color.TRANSPARENT : Theme.secondaryBorder,14),null);
    }
    static void button(Button button, boolean primary) {
        if (button == null) return;
        Context c = button.getContext();
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setMinHeight(dp(c,48)); button.setMinimumHeight(dp(c,48));
        button.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        button.setPadding(dp(c,18),dp(c,8),dp(c,18),dp(c,8));
        button.setBackground(action(c,primary));
    }
    /** Must run before the dialog shows; the switch in More settings turns the movement off. */
    static void animate(Window window) {
        if (window == null) return;
        boolean on = ((TubeApp)window.getContext().getApplicationContext()).animations();
        window.setWindowAnimations(on ? R.style.TubeDialogAnimation : 0);
    }
    static void style(AlertDialog dialog) {
        Window window = dialog.getWindow();
        if (window == null) return;
        Context c = dialog.getContext();
        window.setBackgroundDrawable(shape(c,Theme.card,Theme.border,24));
        // Near the thumb, like YouTube's own menus.
        window.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        WindowManager.LayoutParams place = window.getAttributes();
        place.y = dp(c,12);
        window.setAttributes(place);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.64f);
        int width = Math.min(c.getResources().getDisplayMetrics().widthPixels-dp(c,24),dp(c,420));
        window.setLayout(Math.max(width,dp(c,240)),WindowManager.LayoutParams.WRAP_CONTENT);
        choices(dialog.getListView());
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) { message.setTextColor(Theme.BODY); message.setTextSize(15); message.setLineSpacing(dp(c,3),1f); }
        button(dialog.getButton(AlertDialog.BUTTON_POSITIVE),true);
        button(dialog.getButton(AlertDialog.BUTTON_NEGATIVE),false);
        button(dialog.getButton(AlertDialog.BUTTON_NEUTRAL),false);
        Button done = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (done != null && done.getParent() instanceof LinearLayout) {
            LinearLayout bar = (LinearLayout)done.getParent();
            // Keep the buttons out of the rounded corners, and apart, beside or above each other.
            bar.setPadding(dp(c,16),dp(c,6),dp(c,16),dp(c,14));
            GradientDrawable gap = new GradientDrawable();
            gap.setColor(Color.TRANSPARENT); gap.setSize(dp(c,8),dp(c,8));
            bar.setDividerDrawable(gap);
            bar.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        }
    }
    /** The marks in a list of choices, in the accent color. */
    private static void choices(android.widget.ListView list) {
        if (list == null) return;
        list.setDivider(null);
        list.setOnHierarchyChangeListener(new android.view.ViewGroup.OnHierarchyChangeListener() {
            @Override public void onChildViewAdded(View parent, View row) {
                if (!(row instanceof android.widget.CheckedTextView)) return;
                ColorStateList marks = new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                    new int[]{Theme.accent, 0xff7d8894});
                android.widget.CheckedTextView choice = (android.widget.CheckedTextView)row;
                // The mark is beside the text in one kind of list, and a picture in the text in the other.
                if (choice.getCheckMarkDrawable() != null) choice.setCheckMarkTintList(marks);
                else choice.setCompoundDrawableTintList(marks);
            }
            @Override public void onChildViewRemoved(View parent, View row) {}
        });
    }
    static final class Builder extends AlertDialog.Builder {
        private CharSequence heading, subheading;
        Builder(Context context) { super(context,android.R.style.Theme_Material_Dialog_Alert); }
        @Override public Builder setTitle(CharSequence title) { heading=Texts.t(title); return this; }
        @Override public Builder setMessage(CharSequence message) { super.setMessage(Texts.t(message)); return this; }
        @Override public Builder setPositiveButton(CharSequence text, DialogInterface.OnClickListener action) { super.setPositiveButton(Texts.t(text),action); return this; }
        @Override public Builder setNegativeButton(CharSequence text, DialogInterface.OnClickListener action) { super.setNegativeButton(Texts.t(text),action); return this; }
        @Override public Builder setNeutralButton(CharSequence text, DialogInterface.OnClickListener action) { super.setNeutralButton(Texts.t(text),action); return this; }
        @Override public Builder setTitle(int title) { return setTitle(getContext().getText(title)); }
        /** A small second line. */
        Builder setSubtitle(CharSequence text) { subheading=Texts.t(text); return this; }
        @Override public AlertDialog create() {
            if (heading != null && heading.length()>0) {
                Context c=getContext();
                LinearLayout header = new LinearLayout(c);
                header.setGravity(Gravity.CENTER_VERTICAL);
                header.setPadding(dp(c,24),dp(c,20),dp(c,24),dp(c,12));
                ImageView icon = new ImageView(c); icon.setImageResource(R.drawable.loading_logo);
                icon.setContentDescription("OnlyTube");
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(dp(c,42),dp(c,42));
                size.setMarginEnd(dp(c,14));
                header.addView(icon,size);
                TextView text = new TextView(c);
                text.setText(heading); text.setTextColor(Color.WHITE); text.setTextSize(22);
                text.setTypeface(null,Typeface.BOLD);
                LinearLayout words = new LinearLayout(c);
                words.setOrientation(LinearLayout.VERTICAL);
                words.addView(text);
                if (subheading != null) {
                    TextView second = new TextView(c);
                    second.setTag("onlytube-subtitle");
                    second.setText(subheading); second.setTextColor(Theme.BODY); second.setTextSize(14);
                    words.addView(second);
                }
                header.addView(words,new LinearLayout.LayoutParams(0,-2,1));
                setCustomTitle(header);
            }
            AlertDialog dialog=super.create();
            animate(dialog.getWindow());
            // Build the content now, so that the size and look are final before the
            // first frame. Styling a dialog that already shows makes it jump.
            dialog.create();
            if (dialog.getWindow() != null) dialog.getWindow().getDecorView().setLayoutDirection(
                Texts.rightToLeft() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            style(dialog);
            return dialog;
        }
    }
}
