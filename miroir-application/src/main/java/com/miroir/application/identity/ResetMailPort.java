package com.miroir.application.identity;

public interface ResetMailPort {
    void send(String email, String otp, String accountType, int ttlMinutes);
}
