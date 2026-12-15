package com.miroir.application.returns;

public interface ReturnAccessPort {
    String shopIdForOwner(String ownerId);

    boolean activeAdmin(String adminId);
}
