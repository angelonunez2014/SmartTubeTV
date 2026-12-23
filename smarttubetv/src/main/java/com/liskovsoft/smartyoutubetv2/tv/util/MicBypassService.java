package com.liskovsoft.smartyoutubetv2.tv.util;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;

import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;

/**
 * Videoke fork: on remotes whose mic button goes straight to Google Assistant (no key event reaches apps),
 * close Assistant when it opens over SmartTubeTV and start the app's own voice search instead.
 * Assistant opened from any other app is left alone.
 */
public class MicBypassService extends AccessibilityService {
    private static final String TAG = "MicBypass";
    private static final String ASSISTANT_PKG = "com.google.android.katniss";
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private String mLastPkg;
    private long mLastBypassMs;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.getPackageName() == null) {
            return;
        }

        String pkg = event.getPackageName().toString();
        Log.d(TAG, "window: " + pkg + " / " + event.getClassName());

        if (pkg.startsWith(ASSISTANT_PKG)) {
            long now = System.currentTimeMillis();
            if (getPackageName().equals(mLastPkg) && now - mLastBypassMs > 2_000) {
                mLastBypassMs = now;
                performGlobalAction(GLOBAL_ACTION_BACK);
                // let Assistant release the mic before our recognizer opens it
                mHandler.postDelayed(() -> SearchPresenter.instance(getApplicationContext()).startVoice(), 400);
            }
            return;
        }

        mLastPkg = pkg;
    }

    @Override
    public void onInterrupt() {
    }
}
