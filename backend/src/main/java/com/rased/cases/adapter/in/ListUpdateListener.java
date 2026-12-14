package com.rased.cases.adapter.in;

import com.rased.cases.application.ListUpdateRescreen;
import com.rased.lists.api.ListVersionPublished;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

/**
 * Re-screens known counterparties when a list version becomes current (US-03). Runs after the
 * switch is committed, in its own transaction; Spring Modulith re-sends the event after a crash,
 * and the unique key on list-update cases makes a second run open nothing new.
 */
@Component
class ListUpdateListener {

    private final ListUpdateRescreen rescreen;

    ListUpdateListener(ListUpdateRescreen rescreen) {
        this.rescreen = rescreen;
    }

    @ApplicationModuleListener
    void on(ListVersionPublished published) {
        rescreen.onListVersion(published);
    }
}
