package com.miroir.application.identity;

public interface AccountProfilePort {
    void applyChanges(String userId, com.miroir.application.identity.model.ProfileChanges changes);
}
