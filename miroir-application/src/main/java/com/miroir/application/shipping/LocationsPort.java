package com.miroir.application.shipping;

import java.util.*;

public interface LocationsPort {
    com.miroir.application.shipping.model.RecipientSnapshot migrateRecipient(
            com.miroir.application.shipping.model.RecipientSnapshot address);

    String version();

    List<Map<String, Object>> provinces(boolean v2);

    List<Map<String, Object>> districts(String province);

    List<Map<String, Object>> wards(String parent, boolean v2);

    List<Map<String, Object>> deliveryAreas(String province, String ward);

    Map<String, Object> resolve(Map<String, Object> address);

    com.miroir.application.shipping.model.ResolvedLocation resolve(
            com.miroir.application.shipping.model.LocationSelection selection);

    Map<String, Object> presentation(
            com.miroir.application.shipping.model.ResolvedLocation location);

    Map<String, Object> migrate(Map<String, Object> address);
}
