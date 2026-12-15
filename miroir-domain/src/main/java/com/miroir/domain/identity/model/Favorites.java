package com.miroir.domain.identity.model;

import static com.miroir.domain.shared.DomainViolation.*;
import java.util.*;

public final class Favorites {
    private final String userId;
    private final Set<String> ids;

    public Favorites(String userId, List<String> ids) {
        this.userId = userId;
        this.ids = new LinkedHashSet<>(ids);
    }

    public boolean toggle(String productId, boolean available) {
        boolean remove = ids.contains(productId);
        require(remove || available, Kind.NOT_FOUND, "Product is not available.");
        if (remove) ids.remove(productId);
        else ids.add(productId);
        return !remove;
    }

    public String userId() {
        return userId;
    }

    public List<String> ids() {
        return List.copyOf(ids);
    }
}
