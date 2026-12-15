package com.miroir.application.reporting;

import static com.miroir.application.shared.ApiFailure.require;
import static com.miroir.domain.catalog.ProductPolicy.numberValue;
import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.catalog.CatalogSupport;
import com.miroir.application.shared.*;

import java.util.*;

public final class AdminSupport {

    private final ReadStore store;

    private final com.miroir.application.identity.usecase.ChangeOwnerAccountStatusUseCase
            ownerStatus;

    private final com.miroir.application.billing.usecase.UpdatePlanConfigurationUseCase
            planSettings;

    private final CatalogSupport catalog;

    private final BillingSupport billing;

    private final com.miroir.application.catalog.usecase.SaveProductUseCase productCommands;

    private final com.miroir.application.identity.usecase.SaveAdminShopUseCase shopCommands;

    public AdminSupport(
            ReadStore s,
            CatalogSupport c,
            BillingSupport b,
            com.miroir.domain.billing.repository.PlanConfigurationRepository plans,
            com.miroir.application.identity.usecase.ChangeOwnerAccountStatusUseCase
                    transactionalChangeOwnerAccountStatusUseCase,
            com.miroir.application.catalog.usecase.SaveProductUseCase
                    transactionalSaveProductUseCase,
            com.miroir.application.identity.usecase.SaveAdminShopUseCase
                    transactionalSaveAdminShopUseCase) {
        ownerStatus = transactionalChangeOwnerAccountStatusUseCase;
        planSettings =
                new com.miroir.application.billing.usecase.UpdatePlanConfigurationUseCase(plans);
        store = s;
        productCommands = transactionalSaveProductUseCase;
        shopCommands = transactionalSaveAdminShopUseCase;
        catalog = c;
        billing = b;
    }

    private Map<String, Object> ownerView(Map<String, Object> o) {
        return pick(o, "id", "email", "name", "status", "createdAt", "updatedAt");
    }

    private Map<String, Object> shopView(Map<String, Object> s) {
        var o = store.one("shop_owners", m("id", s.get("ownerId")));
        var out = pick(s, "id", "name", "slug", "status", "createdAt", "updatedAt");
        out.putAll(
                m(
                        "ownerId",
                        text(s, "ownerId"),
                        "owner",
                        o == null ? null : ownerView(o),
                        "description",
                        s.getOrDefault("description", ""),
                        "logoUrl",
                        s.getOrDefault("logoUrl", ""),
                        "coverUrl",
                        s.getOrDefault("coverUrl", ""),
                        "contact",
                        s.getOrDefault("contact", m()),
                        "productCount",
                        store.count("products", m("shopId", s.get("id")))));
        return out;
    }

    private void search(Map<String, Object> f, String search, String... fields) {
        String term = search.trim();
        if (!term.isBlank())
            f.put(
                    "$or",
                    Arrays.stream(fields)
                            .map(k -> m(k, m("$regex", term, "$options", "i")))
                            .toList());
    }

    private Map<String, Object> shop(String id) {
        var s = store.one("shops", m("id", id));
        require(s != null, 404, "Shop was not found.");
        return s;
    }

    public List<Map<String, Object>> owners(
            com.miroir.application.reporting.query.AdminFilterQuery inputQuery) {
        var q = inputQuery;
        String status = str(q.status());
        if (q.status() == null) status = "pending";
        var f = m();
        if (!status.isBlank() && !"all".equals(status)) f.put("status", status);
        return store.find("shop_owners", f, m("createdAt", -1), 0, 0).stream()
                .map(
                        o -> {
                            var out = ownerView(o);
                            var s = obj(o.get("subscription"));
                            out.put(
                                    "subscription",
                                    o.get("subscription") == null
                                            ? null
                                            : m(
                                                    "planCode",
                                                    s.get("planCode"),
                                                    "expiresAt",
                                                    s.get("expiresAt"),
                                                    "grantType",
                                                    s.get("grantType"),
                                                    "status",
                                                    s.get("status"),
                                                    "startsAt",
                                                    s.get("startsAt"),
                                                    "suspendedAt",
                                                    s.get("suspendedAt")));
                            return out;
                        })
                .toList();
    }

    public Map<String, Object> ownerStatus(String id, String status) {
        ownerStatus.execute(id, status);
        return ownerView(store.one("shop_owners", m("id", id)));
    }

    public List<Map<String, Object>> shops(
            com.miroir.application.reporting.query.AdminFilterQuery inputQuery) {
        var q = inputQuery;
        var f = m();
        if (!str(q.status()).isBlank() && !"all".equals(str(q.status())))
            f.put("status", str(q.status()));
        search(f, str(q.search()), "name", "slug", "description");
        return store.find("shops", f, m("createdAt", -1), 0, 0).stream()
                .map(this::shopView)
                .toList();
    }

    public Map<String, Object> saveShop(
            String id, com.miroir.application.identity.command.ShopEditCommand inputCommand) {
        boolean create = id == null;
        if (!create) shop(id);
        String name = null, slug = null, owner = null, status = null;
        if (create || (inputCommand.name() != null)) {
            name = str(inputCommand.name()).trim();
            require(
                    !name.isBlank(),
                    400,
                    create ? "Shop name is required." : "Shop name cannot be empty.");
        }
        if (create || (inputCommand.slug() != null)) {
            slug =
                    ((inputCommand.slug() != null)
                                    ? str(inputCommand.slug())
                                    : str(inputCommand.name()))
                            .trim()
                            .toLowerCase(Locale.ROOT)
                            .replaceAll("[^a-z0-9]+", "-")
                            .replaceAll("^-+|-+$", "");
            require(
                    !slug.isBlank(),
                    400,
                    create ? "Shop slug is required." : "Shop slug cannot be empty.");
            require(
                    store.one("shops", m("slug", slug, "id", m("$ne", id))) == null,
                    409,
                    "Shop slug is already used.");
        }
        boolean ownerChanged = create || (inputCommand.ownerId() != null);
        if (ownerChanged) {
            owner = str(inputCommand.ownerId()).trim();
            if (!owner.isEmpty()) {
                var account = store.one("shop_owners", m("id", owner));
                require(account != null, 404, "Shop owner was not found.");
                require(
                        "active".equals(account.get("status")),
                        400,
                        "Shop owner must be active before assignment.");
                require(
                        store.one("shops", m("ownerId", owner, "id", m("$ne", id))) == null,
                        409,
                        "This shop owner is already assigned to another shop.");
            }
            if (owner.isEmpty()) owner = null;
        }
        if (create)
            status =
                    List.of("active", "inactive").contains(str(inputCommand.status()))
                            ? str(inputCommand.status())
                            : "active";
        else if ((inputCommand.status() != null)) {
            status = str(inputCommand.status());
            require(
                    List.of("active", "inactive").contains(status),
                    400,
                    "Shop status must be active or inactive.");
        }
        var edit =
                new com.miroir.application.identity.usecase.SaveAdminShopUseCase.Edit(
                        name, slug, status, ownerChanged, owner);
        var changed =
                shopCommands.execute(
                        id,
                        edit,
                        com.miroir.application.identity.model.ShopAttributes.normalize(
                                inputCommand, create));
        return shopView(store.one("shops", m("id", changed.id())));
    }

    private boolean missing(Map<String, Object> p) {
        return List.of(
                        "category",
                        "description",
                        "gender",
                        "colors",
                        "styleTags",
                        "occasionTags",
                        "material",
                        "fitType")
                .stream()
                .anyMatch(k -> p.get(k) instanceof List<?> l ? l.isEmpty() : text(p, k).isBlank());
    }

    public List<Map<String, Object>> products(
            String shopId, com.miroir.application.reporting.query.AdminFilterQuery inputQuery) {
        var q = inputQuery;
        shop(shopId);
        var f = m("shopId", shopId);
        if (!str(q.status()).isBlank() && !"all".equals(str(q.status())))
            f.put("status", str(q.status()));
        if (!str(q.category()).isBlank()) f.put("category", str(q.category()));
        search(f, str(q.search()), "name", "category", "material", "fitType");
        return store.find("products", f, m("createdAt", -1), 0, 0).stream()
                .filter(p -> !"true".equals("") || missing(p))
                .map(p -> catalog.publicProduct(p, false))
                .toList();
    }

    public Map<String, Object> saveProduct(
            String shopId,
            String productId,
            com.miroir.application.catalog.command.ProductEditCommand inputCommand) {
        boolean create = productId == null;
        var old = create ? m() : store.one("products", m("id", productId));
        require(old != null, 404, "Product was not found.");
        if (!create) shopId = text(old, "shopId");
        else shop(shopId);
        var normalized =
                com.miroir.application.catalog.ProductInputNormalizer.normalize(
                        inputCommand, !create, true);
        require(normalized.errors().isEmpty(), 400, String.join(" ", normalized.errors()));
        var changes = create ? normalized.changes().adminCreationDefaults() : normalized.changes();
        String nextId =
                create
                        ? (str(inputCommand.id()).isBlank() ? id() : str(inputCommand.id()).trim())
                        : productId;
        if (create)
            require(
                    store.one("products", m("id", nextId)) == null,
                    409,
                    "Product id is already used.");
        boolean embedding =
                !create
                        && ((inputCommand.name() != null)
                                || (inputCommand.category() != null)
                                || (inputCommand.description() != null)
                                || (inputCommand.colors() != null)
                                || (inputCommand.styleTags() != null)
                                || (inputCommand.occasionTags() != null)
                                || (inputCommand.gender() != null)
                                || (inputCommand.fitType() != null));
        var edit =
                new com.miroir.domain.catalog.model.Product.Edit(
                        changes.name().specified() ? changes.name().value() : null,
                        changes.price().specified()
                                ? new com.miroir.domain.catalog.model.ProductPrice(
                                        changes.price().value())
                                : null,
                        changes.status().specified() ? changes.status().value() : null,
                        embedding);
        return catalog.publicProduct(
                productCommands.execute(
                        nextId, shopId, edit, create, true, java.time.Instant.now(), changes),
                true);
    }

    public Map<String, Object> updatePlan(
            String code, com.miroir.application.billing.command.PlanEditCommand inputCommand) {
        var base = billing.offer(code);
        require(base != null && code.equals(base.code()), 404, "Invalid payment plan.");
        double amount =
                (inputCommand.amount() != null)
                        ? numberValue(inputCommand.amount())
                        : (double) base.amount();
        DomainFailures.translate(
                () -> {
                    com.miroir.domain.billing.model.PlanConfiguration.validate(
                            amount,
                            inputCommand.trialEnabled() == null
                                    || (inputCommand.trialEnabled() != null),
                            Boolean.TRUE.equals(inputCommand.trialEnabled()));
                    return null;
                });
        planSettings.execute(
                new com.miroir.domain.billing.model.PlanConfiguration(
                        code,
                        base.accountType(),
                        new com.miroir.domain.shared.Money((long) amount),
                        str(inputCommand.name()).isBlank()
                                ? base.name()
                                : str(inputCommand.name()).trim(),
                        base.description(),
                        (inputCommand.features() != null)
                                ? listOrEmpty(inputCommand.features())
                                : base.features(),
                        java.time.Instant.now()));
        return billing.plan(code);
    }

    public List<Map<String, Object>> invoices() {
        return store.find("billing_invoices", m(), m("createdAt", -1), 0, 0);
    }
}
