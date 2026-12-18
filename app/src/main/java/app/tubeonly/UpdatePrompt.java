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

    UpdatePrompt(Activity activity, Stage stage, String version, Runnable primaryAction, Runnable cancelDownload) {
        super(activity);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.update_prompt);
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(.64f);

        View card = findViewById(R.id.update_card);
        card.setBackground(shape(0xff181b21, 0xff323943, 24));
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
        primary.setBackground(buttonBackground(activity.getColor(R.color.brand_blue), Color.TRANSPARENT, 0x30000000));
        secondary.setBackground(buttonBackground(0xff20242b, 0xff363e49, 0x25ffffff));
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
                title.setText(R.string.update_available_title);
                body.setText(R.string.update_available_body);
                primary.setText(R.string.update_download_action);
                break;
            case DOWNLOADING:
                title.setText(R.string.update_downloading_title);
                body.setVisibility(View.GONE);
                findViewById(R.id.update_progress_group).setVisibility(View.VISIBLE);
                progress.setIndeterminate(true);
                primary.setVisibility(View.GONE);
                secondary.setText(android.R.string.cancel);
                setCancelable(false);
                break;
            case READY:
                title.setText(R.string.update_ready_title);
                body.setText(R.string.update_ready_body);
                primary.setText(R.string.update_install_action);
                break;
            case FAILED:
                title.setText(R.string.update_failed_title);
                body.setText(R.string.update_failed_body);
                primary.setText(R.string.update_retry_action);
                break;
        }
    }

    @Override public void show() {
        super.show();
        int available = getContext().getResources().getDisplayMetrics().widthPixels - dp(32);
        getWindow().setLayout(Math.min(available, dp(400)), WindowManager.LayoutParams.WRAP_CONTENT);
    }

    void setDownloadProgress(int percent) {
        if (percent >= 100) {
            progressLabel.setText(R.string.update_verifying);
            progress.setIndeterminate(true);
        } else if (percent >= 0) {
            progress.setIndeterminate(false);
            progress.setProgress(percent);
            progressLabel.setText(NumberFormat.getPercentInstance().format(percent / 100.0));
        } else if (percent < -2) {
            progressLabel.setText(getContext().getString(R.string.update_downloaded_amount, -percent - 2));
        }
    }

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
