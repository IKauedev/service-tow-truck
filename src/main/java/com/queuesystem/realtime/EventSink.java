package com.queuesystem.realtime;

import com.queuesystem.domain.QueueEvent;

/** A transport that delivers events to the clients connected to this instance. */
public interface EventSink {

    void deliver(QueueEvent event);

    int clientCount();
}
