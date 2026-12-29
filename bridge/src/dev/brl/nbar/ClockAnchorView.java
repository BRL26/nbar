package dev.brl.nbar;

import android.content.Context;
import android.view.View;

/**
 * Invisible stand-in for Samsung's facewidget_clock_container view.
 *
 * OneFluid's oj.t() discovers its clock anchor by class name containing
 * "clock" plus bounds/size checks, so this class name is intentional. The
 * bridge places it inside Nothing OS's keyguard_root_view at the Compose
 * clock bounds and hands it to oj as N3.
 */
public final class ClockAnchorView extends View {
    public ClockAnchorView(Context context) {
        super(context);
        setAlpha(0f);
        setClickable(false);
        setFocusable(false);
        setWillNotDraw(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
}
