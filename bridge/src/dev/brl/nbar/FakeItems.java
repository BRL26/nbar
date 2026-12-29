package dev.brl.nbar;

import java.util.List;

/**
 * Static field that gx.V4 is pointed at so gx.a() reads our test list instead
 * of Samsung's OngoingActivityDataHelper.mOngoingActivityLists.
 */
public final class FakeItems {
    private FakeItems() {
    }

    public static volatile List<Object> items;
}
