package dev.brl.nbar;

/**
 * OneFluid now-bar item backed by a real StatusBarNotification/media session.
 * gx reads these fields by name through reflection (same names it expects on
 * Samsung's OngoingActivityData items).
 */
public final class RealItem {
    public String mNotiID;
    public boolean mIsMediaOngoingData;
    public CharSequence mPrimaryInfo;
    public CharSequence mSecondaryInfo;
    public int mUserId;
    public int mChipBackground;
    public Object mChipIcon;
    public Object mAppIcon;
    public Object mCardIcon;
    public Object mNowbarIcon;
    public Object mPendingIntent;
    public Object mOngoingOAExpandView;
    public Object mCustomExpandedCardView;
    public Object mNotificationEntry;

    /** gx reads mNotificationEntry.mSbn to recover the StatusBarNotification. */
    public static final class Entry {
        public Object mSbn;

        public Entry(Object sbn) {
            this.mSbn = sbn;
        }
    }
}
