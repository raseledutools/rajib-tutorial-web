package com.rajibtutorial.rasclone;

import android.content.Context;
import android.content.Intent;

/** Finds the full-page and floating components of a Claude slot (each lives in its own process). */
final class SlotRegistry {

    private SlotRegistry() {
    }

    static Class<?> activity(int slot) {
        switch (slot) {
            case 1: return Slot1Activity.class;
            case 2: return Slot2Activity.class;
            case 3: return Slot3Activity.class;
            case 4: return Slot4Activity.class;
            default: return Slot5Activity.class;
        }
    }

    static Class<?> service(int slot) {
        switch (slot) {
            case 1: return FloatService1.class;
            case 2: return FloatService2.class;
            case 3: return FloatService3.class;
            case 4: return FloatService4.class;
            default: return FloatService5.class;
        }
    }

    static Intent fullIntent(Context c, int slot, String url, String name, String css, String js) {
        Intent i = new Intent(c, activity(slot)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (url != null) i.putExtra(SlotActivity.EXTRA_URL, url);
        return i.putExtra(SlotActivity.EXTRA_NAME, name)
                .putExtra(SlotActivity.EXTRA_CSS, css)
                .putExtra(SlotActivity.EXTRA_JS, js);
    }

    static Intent floatIntent(Context c, int slot, String action, String name, String css, String js) {
        return new Intent(c, service(slot)).setAction(action)
                .putExtra(SlotActivity.EXTRA_NAME, name)
                .putExtra(SlotActivity.EXTRA_CSS, css)
                .putExtra(SlotActivity.EXTRA_JS, js);
    }
}
