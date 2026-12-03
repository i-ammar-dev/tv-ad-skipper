package com.tclremote.adskip;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceManager;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Watches the screen while the YouTube app (on Android TV / Google TV) is in front,
 * and taps the "Skip ad" button the moment it becomes clickable.
 *
 * No AI, no network: this reads the on-screen accessibility tree that Android already
 * builds for every app (the same information a screen reader uses) and looks for a
 * node whose text or view-id matches a short list of known "skip" labels. When one is
 * found AND it reports itself as clickable, we ask Android to perform a click on it.
 *
 * Honest limits (see README.md):
 *  - Only works while YouTube is the app in the foreground.
 *  - Cannot click anything before the TV marks it clickable: pre-roll ads with no skip
 *    option, or a countdown before Skip appears, cannot be shortened.
 *  - YouTube occasionally renames or restructures this button; the label list below is
 *    the thing to update if skipping stops working.
 */
public class AdSkipService extends AccessibilityService {
    private static final String TAG = "AdSkipService";
    private static final String TARGET_PACKAGE = "com.google.android.youtube.tv";
    private static final String TARGET_PACKAGE_ALT = "com.google.android.youtube"; // some TVs run the phone build

    // Known labels for the skip button across YouTube's Android TV versions / languages fall back
    // to English, which YouTube always includes even on non-English TVs as of early 2026.
    private static final String[] SKIP_TEXT_MATCHES = {
        "skip ad", "skip ads", "skip advert", "skip advertisement"
    };
    // View-id fragments seen in different YouTube TV builds (the id survives UI re-skins
    // better than the visible text, so this is checked first).
    private static final String[] SKIP_ID_FRAGMENTS = {
        "skip_ad_button", "skip_button", "ad_skip_button"
    };

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private SharedPreferences prefs;
    private int skipCount;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        prefs = PreferenceManager.getDefaultSharedPreferences(this);
        skipCount = prefs.getInt(Prefs.KEY_SKIP_COUNT, 0);

        // We only need window-content-changed events from the YouTube package; this keeps
        // the service lightweight and battery/CPU-friendly compared to watching every app.
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) info = new AccessibilityServiceInfo();
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
                | AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED;
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC;
        info.flags = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        info.packageNames = new String[]{TARGET_PACKAGE, TARGET_PACKAGE_ALT};
        info.notificationTimeout = 150; // check a few times a second; cheap, and skip windows are short
        setServiceInfo(info);
        Log.i(TAG, "AdSkipService connected, watching " + TARGET_PACKAGE);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (!enabled()) return;
        CharSequence pkg = event.getPackageName();
        if (pkg == null) return;
        String p = pkg.toString();
        if (!TARGET_PACKAGE.equals(p) && !TARGET_PACKAGE_ALT.equals(p)) return;

        // Debounced on the main handler so a burst of events (common during an ad's UI
        // animating in) doesn't scan the tree many times a second.
        mainHandler.removeCallbacks(scanRunnable);
        mainHandler.postDelayed(scanRunnable, 80);
    }

    private final Runnable scanRunnable = this::scanAndSkip;

    private void scanAndSkip() {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return;
        try {
            AccessibilityNodeInfo target = findSkipButton(root);
            if (target != null) {
                boolean clicked = clickNode(target);
                if (clicked) {
                    skipCount++;
                    prefs.edit().putInt(Prefs.KEY_SKIP_COUNT, skipCount)
                            .putLong(Prefs.KEY_LAST_SKIP_AT, System.currentTimeMillis()).apply();
                    Log.i(TAG, "Skipped an ad (" + skipCount + " total)");
                }
                target.recycle();
            }
        } finally {
            root.recycle();
        }
    }

    /** Depth-first search for a clickable node matching a known skip-button id or label. */
    private AccessibilityNodeInfo findSkipButton(AccessibilityNodeInfo node) {
        if (node == null) return null;

        // 1) view-id match (fast path: Android lets us ask for nodes by id directly)
        for (String frag : SKIP_ID_FRAGMENTS) {
            List<AccessibilityNodeInfo> byId = new ArrayList<>();
            collectById(node, frag, byId);
            for (AccessibilityNodeInfo n : byId) {
                if (isUsableSkipNode(n)) return n;
                n.recycle();
            }
        }

        // 2) text / content-description match, depth-first
        return findByText(node);
    }

    private void collectById(AccessibilityNodeInfo node, String idFragment, List<AccessibilityNodeInfo> out) {
        if (node == null) return;
        String vid = node.getViewIdResourceName();
        if (vid != null && vid.toLowerCase(Locale.US).contains(idFragment)) {
            out.add(AccessibilityNodeInfo.obtain(node));
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            collectById(child, idFragment, out);
            child.recycle();
        }
    }

    private AccessibilityNodeInfo findByText(AccessibilityNodeInfo node) {
        if (node == null) return null;
        if (matchesSkipLabel(node)) {
            AccessibilityNodeInfo usable = nearestClickableSelfOrAncestor(node);
            if (usable != null) return usable;
        }
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = findByText(child);
            child.recycle();
            if (found != null) return found;
        }
        return null;
    }

    private boolean matchesSkipLabel(AccessibilityNodeInfo node) {
        String text = textOf(node.getText());
        String desc = textOf(node.getContentDescription());
        return containsAny(text, SKIP_TEXT_MATCHES) || containsAny(desc, SKIP_TEXT_MATCHES);
    }

    private boolean containsAny(String haystack, String[] needles) {
        if (haystack == null || haystack.isEmpty()) return false;
        String h = haystack.toLowerCase(Locale.US);
        for (String n : needles) if (h.contains(n)) return true;
        return false;
    }

    private String textOf(CharSequence cs) { return cs == null ? null : cs.toString(); }

    /** The label is often on a child TextView/ImageView; walk up to the clickable container. */
    private AccessibilityNodeInfo nearestClickableSelfOrAncestor(AccessibilityNodeInfo node) {
        AccessibilityNodeInfo current = AccessibilityNodeInfo.obtain(node);
        int hops = 0;
        while (current != null && hops < 5) {
            if (isUsableSkipNode(current)) return current;
            AccessibilityNodeInfo parent = current.getParent();
            current.recycle();
            current = parent;
            hops++;
        }
        if (current != null) current.recycle();
        return null;
    }

    /** Clickable AND currently enabled/visible — i.e. the TV has actually revealed Skip. */
    private boolean isUsableSkipNode(AccessibilityNodeInfo n) {
        return n != null && n.isClickable() && n.isEnabled() && n.isVisibleToUser();
    }

    private boolean clickNode(AccessibilityNodeInfo node) {
        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
    }

    @Override
    public void onInterrupt() {
        Log.w(TAG, "Service interrupted by the system");
    }

    private boolean enabled() {
        return prefs.getBoolean(Prefs.KEY_ENABLED, true);
    }
}
