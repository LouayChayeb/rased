package com.rased.assistant.port;

import com.rased.assistant.domain.Interaction;

/** Where assistant interactions are kept (T-5.9). Insert only: nothing updates or deletes one. */
public interface InteractionLog {

    void save(Interaction interaction);
}
