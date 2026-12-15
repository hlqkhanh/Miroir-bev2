package com.miroir.application.conversation;

public interface RealtimePort {
    void emit(String room, String event, Object payload);

    void disconnect(String room);
}
