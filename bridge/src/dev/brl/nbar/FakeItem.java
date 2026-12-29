package dev.brl.nbar;

/**
 * Hardcoded OneFluid "ongoing activity" item for the Phase 3 Fluid Bar test.
 * gx reads these fields by name through reflection (gx.Z(obj, "fieldName")).
 */
public final class FakeItem {
    public String mNotiID = "onefluid-bridge-test-1";
    public boolean mIsMediaOngoingData = false;
    public CharSequence mPrimaryInfo = "Now brief";
    public CharSequence mSecondaryInfo = "Get today's highlights";
    public int mUserId = 0;
    public int mChipBackground = 0;
    public Object mChipIcon;
    public Object mAppIcon;
    public Object mCardIcon;
    public Object mNowbarIcon;
    public Object mPendingIntent;
    public Object mOngoingOAExpandView;
    public Object mCustomExpandedCardView;
    public Object mNotificationEntry;
}
