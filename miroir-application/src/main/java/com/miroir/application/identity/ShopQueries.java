package com.miroir.application.identity;

import java.util.*;

/** JSON response projections; shop business behavior lives in the Shop aggregate. */
public interface ShopQueries {
    Map<String, Object> presentation(String shopId);

    List<Map<String, Object>> presentationsForOwner(String ownerId);
}
