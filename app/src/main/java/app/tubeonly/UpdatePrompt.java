package app.tubeonly;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import java.text.NumberFormat;

/** The OnlyTube prompts that lead up to the system installer. */
final class UpdatePrompt extends Dialog {
    enum Stage { AVAILABLE, DOWNLOADING, READY, FAILED }

    private final ProgressBar progress;
    private final TextView progressLabel;

    UpdatePrompt(Activity activity, Stage stage, String version, String notes, Runnable primaryAction, Runnable cancelDownload) {
        super(activity);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.update_prompt);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.64f);
        TubeDialog.animate(window);
        // Before it shows: a later change of width would make the prompt jump.
        int available = activity.getResources().getDisplayMetrics().widthPixels - dp(32);
        window.setLayout(Math.min(available, dp(400)), WindowManager.LayoutParams.WRAP_CONTENT);

        View card = findViewById(R.id.update_card);
        card.setBackground(TubeDialog.shape(activity,Theme.card,Theme.border,24));
        TextView versionLabel = findViewById(R.id.update_version);
        versionLabel.setText(activity.getString(R.string.update_version_label, version));
        versionLabel.setBackground(shape(0xff243443, Color.TRANSPARENT, 12));
        View logo = findViewById(R.id.update_logo);
        logo.setBackground(shape(activity.getColor(R.color.brand_blue), Color.TRANSPARENT, 12));
        logo.setClipToOutline(true);

        TextView title = findViewById(R.id.update_title);
        TextView body = findViewById(R.id.update_body);
        Button primary = findViewById(R.id.update_primary);
        Button secondary = findViewById(R.id.update_secondary);
        progress = findViewById(R.id.update_progress);
        progressLabel = findViewById(R.id.update_progress_label);
        ((TextView)findViewById(R.id.update_notes_title)).setText(text(R.string.update_notes_title));
        progress.setContentDescription(text(R.string.update_progress_description));
        progressLabel.setText(text(R.string.update_starting));
        secondary.setText(text(R.string.update_later_action));
        primary.setBackground(TubeDialog.action(activity,true));
        secondary.setBackground(TubeDialog.action(activity,false));
        primary.setOnClickListener(view -> {
            dismiss();
            if (primaryAction != null) primaryAction.run();
        });
        secondary.setOnClickListener(view -> {
            dismiss();
            if (cancelDownload != null) cancelDownload.run();
        });

        switch (stage) {
            case AVAILABLE:
                title.setText(text(R.string.update_available_title));
                body.setText(text(R.string.update_available_body));
                if (notes != null && !notes.isEmpty()) {
                    findViewById(R.id.update_notes_title).setVisibility(View.VISIBLE);
                    TextView added = findViewById(R.id.update_notes);
                    added.setText(notes);
                    added.setVisibility(View.VISIBLE);
                }
                primary.setText(text(R.string.update_download_action));
                break;
            case DOWNLOADING:
                title.setText(text(R.string.update_downloading_title));
                body.setVisibility(View.GONE);
                findViewById(R.id.update_progress_group).setVisibility(View.VISIBLE);
                progress.setIndeterminate(true);
                primary.setVisibility(View.GONE);
                secondary.setText(Texts.t("Cancel"));
                setCancelable(false);
                break;
            case READY:
                title.setText(text(R.string.update_ready_title));
                body.setText(text(R.string.update_ready_body));
                primary.setText(text(R.string.update_install_action));
                break;
            case FAILED:
                title.setText(text(R.string.update_failed_title));
                body.setText(text(R.string.update_failed_body));
                primary.setText(text(R.string.update_retry_action));
                break;
        }
    }

    void setDownloadProgress(int percent) {
        if (percent >= 100) {
            progressLabel.setText(text(R.string.update_verifying));
            progress.setIndeterminate(true);
        } else if (percent >= 0) {
            progress.setIndeterminate(false);
            progress.setProgress(percent);
            progressLabel.setText(NumberFormat.getPercentInstance().format(percent / 100.0));
        } else if (percent < -2) {
            progressLabel.setText(Texts.t(getContext().getString(R.string.update_downloaded_amount), -percent - 2));
        }
    }

    private String text(int id) { return Texts.t(getContext().getString(id)); }

    private int dp(int value) {
        return Math.round(value * getContext().getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        if (stroke != Color.TRANSPARENT) shape.setStroke(dp(1), stroke);
        return shape;
    }

    private RippleDrawable buttonBackground(int color, int stroke, int ripple) {
        return new RippleDrawable(ColorStateList.valueOf(ripple), shape(color, stroke, 14), null);
    }
}
