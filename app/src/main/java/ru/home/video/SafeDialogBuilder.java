package ru.home.video;

import android.app.AlertDialog;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/** VL-009: avoid a null native ScrollBarDrawable on the affected Android build.
 * Scroll gestures, focus, list selection and keyboard navigation remain enabled.
 */
final class SafeDialogBuilder extends AlertDialog.Builder {
    SafeDialogBuilder(Context context, int theme) { super(context, theme); }

    static void hideScrollBars(View view) {
        view.setVerticalScrollBarEnabled(false);
        view.setHorizontalScrollBarEnabled(false);
    }

    private static void hideTree(View view) {
        hideScrollBars(view);
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) hideTree(group.getChildAt(i));
        }
    }

    @Override public AlertDialog create() {
        AlertDialog dialog = super.create();
        // Install before show: native AlertController adds its views during onCreate.
        // OnPreDraw runs after those views have been inflated, before their first draw.
        View decor = dialog.getWindow().getDecorView();
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                decor.getViewTreeObserver().removeOnPreDrawListener(this);
                hideTree(decor);
                return true;
            }
        });
        return dialog;
    }

    @Override public AlertDialog show() {
        AlertDialog dialog = create();
        dialog.show();
        return dialog;
    }
}
