package com.miroir.application.commerce;

/** Resolves current shop ownership; a historical owner snapshot is not an authorization source. */
@FunctionalInterface
public interface OrderAccessPort {
    String shopIdForOwner(String ownerId);
}
