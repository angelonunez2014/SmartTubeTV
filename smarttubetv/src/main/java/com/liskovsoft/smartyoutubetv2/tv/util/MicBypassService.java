package com.liskovsoft.smartyoutubetv2.tv.util;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.liskovsoft.smartyoutubetv2.common.app.presenters.SearchPresenter;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Videoke fork: on remotes whose mic button goes straight to Google Assistant (no key event reaches apps),
 * let Assistant listen (only it gets the remote's audio), read the words it shows on screen,
 * then close Assistant and search those words in SmartTubeTV.
 * Assistant opened from any other app is left alone.
 */
public class MicBypassService extends AccessibilityService {
    private static final String TAG = "MicBypass";
    private static final String ASSISTANT_PKG = "com.google.android.katniss";
    private static final long STABLE_MS = 1_000;
    private static final long CAPTURE_TIMEOUT_MS = 15_000;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private String mLastPkg;
    private boolean mCapturing;
    private long mCaptureStartMs;
    private final Set<String> mInitialTexts = new HashSet<>(); // prompts shown before speech ("Listening…")
    private boolean mInitialTaken;
    private String mHeard;
    private long mGuardUntilMs; // after our search, Assistant may still open its own results
    private long mResultsOpeningUntilMs;
    private final Runnable mSubmit = this::submit;
    private final Runnable mGiveUp = () -> mCapturing = false;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence pkgSeq = event.getPackageName();
        String pkg = pkgSeq != null ? pkgSeq.toString() : null;

        if (mCapturing) {
            if (pkg != null && pkg.startsWith(ASSISTANT_PKG)) {
                readAssistantText();
            } else if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != null
                    && !pkg.equals(getPackageName()) && !pkg.equals("com.android.systemui") && mHeard != null) {
                // Assistant finished first and opened its own results: go back and search in the app
                Log.d(TAG, "assistant opened " + pkg + ", submitting");
                submit();
            }
            return;
        }

        if (event.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || pkg == null) {
            return;
        }

        Log.d(TAG, "window: " + pkg + " / " + event.getClassName());

        String cls = String.valueOf(event.getClassName());
        long now = System.currentTimeMillis();
        boolean newVoicePlate = pkg.startsWith(ASSISTANT_PKG) && "android.widget.FrameLayout".equals(cls);
        // A plain Home press shows only HomeActivity; Google's results start with another screen (gateway, deep link)
        boolean homeOnly = cls.endsWith(".home.HomeActivity") && now >= mResultsOpeningUntilMs;
        if (now < mGuardUntilMs && !newVoicePlate && !homeOnly && !pkg.equals(getPackageName()) && !pkg.equals("com.android.systemui")) {
            // Assistant already had the final words and opened Google's results: bring our search back on top.
            // Google opens its results in steps (gateway, then home), so the next few seconds are caught too.
            mResultsOpeningUntilMs = now + 3_000;
            Log.d(TAG, "guard: " + pkg + " / " + cls + ", back to search");
            Intent intent = new Intent(this, com.liskovsoft.smartyoutubetv2.tv.ui.search.tags.SearchTagsActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            return;
        }

        if (pkg.startsWith(ASSISTANT_PKG)) {
            if (getPackageName().equals(mLastPkg)) {
                startCapture();
            }
            return;
        }

        mLastPkg = pkg;
    }

    private void startCapture() {
        Log.d(TAG, "capture start");
        mCapturing = true;
        mCaptureStartMs = System.currentTimeMillis();
        mInitialTexts.clear();
        mInitialTaken = false;
        mHeard = null;
        mHandler.removeCallbacks(mSubmit);
        mHandler.removeCallbacks(mGiveUp);
        mHandler.postDelayed(mGiveUp, CAPTURE_TIMEOUT_MS);
        readAssistantText();
    }

    private void readAssistantText() {
        Set<String> texts = new HashSet<>();
        List<AccessibilityWindowInfo> windows = getWindows();
        for (AccessibilityWindowInfo window : windows) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null && root.getPackageName() != null && root.getPackageName().toString().startsWith(ASSISTANT_PKG)) {
                collect(root, texts, 0);
            }
        }

        if (!mInitialTaken) {
            // shortcut: texts present in the first ~600ms are treated as prompts, not speech
            if (System.currentTimeMillis() - mCaptureStartMs < 600) {
                mInitialTexts.addAll(texts);
                return;
            }
            mInitialTaken = true;
        }

        // Assistant's idle screen ("Ask me a question, or try a suggestion" + suggestions): nothing said yet
        for (String text : texts) {
            if (text.startsWith("Ask me") || text.contains("try a suggestion")) return;
        }

        String best = null;
        for (String text : texts) {
            if (mInitialTexts.contains(text) || text.equals("Send feedback")) continue;
            if (best == null || text.length() > best.length()) best = text;
        }

        if (best != null && !best.equals(mHeard)) {
            Log.d(TAG, "heard: " + best + " (all: " + texts + ")");
            mHeard = best;
            mHandler.removeCallbacks(mSubmit);
            mHandler.postDelayed(mSubmit, STABLE_MS);
        }
    }

    private static void collect(AccessibilityNodeInfo node, Set<String> out, int depth) {
        if (node == null || depth > 30) return;
        CharSequence text = node.getText();
        if (!TextUtils.isEmpty(text) && text.toString().trim().length() > 1) {
            out.add(text.toString().trim());
            Log.d(TAG, "node " + node.getViewIdResourceName() + " = " + text);
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            collect(node.getChild(i), out, depth + 1);
        }
    }

    private void submit() {
        if (!mCapturing || mHeard == null) return;
        mCapturing = false;
        mHandler.removeCallbacks(mSubmit);
        mHandler.removeCallbacks(mGiveUp);
        String query = mHeard;
        mGuardUntilMs = System.currentTimeMillis() + 20_000; // Assistant was seen opening results 6s later
        Log.d(TAG, "search: " + query);
        performGlobalAction(GLOBAL_ACTION_BACK);
        mHandler.postDelayed(() -> SearchPresenter.instance(getApplicationContext()).startSearch(query), 400);
    }

    @Override
    public void onInterrupt() {
    }
}
