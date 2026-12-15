package com.miroir.domain.catalog;

import static org.junit.jupiter.api.Assertions.*;
import com.miroir.domain.catalog.model.*;
import com.miroir.domain.identity.model.*;
import com.miroir.domain.shared.DomainViolation;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ProductAndShopTest {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");

    @Test
    void catalogPricesRetainTheLegacyDecimalContract() {
        var p = Product.create("p", "s", "Dress", new ProductPrice(123.5), "draft", true, now);
        assertEquals(123.5, p.price().amount());
        p.changeStatus("published", now);
        assertEquals(123.5, p.price().amount());
        assertThrows(DomainViolation.class, () -> new ProductPrice(Double.NaN));
    }

    @Test
    void publishingRequiresAnActiveShopDuringProductEditing() {
        var p = Product.create("p", "s", "Dress", new ProductPrice(123.5), "draft", true, now);
        assertThrows(
                DomainViolation.class,
                () -> p.edit(new Product.Edit(null, null, "published", false), false, now));
        assertEquals("draft", p.status());
        p.edit(new Product.Edit("New dress", null, null, true), true, now);
        assertTrue(p.changes().contains(Product.Field.EMBEDDING_RESET));
    }

    @Test
    void incompleteBankSettingsCannotEnableTransferAndPartialEditsKeepOtherDetails() {
        var partial =
                new BankTransferSettings(true, " Bank ", "Customer", "123", "", "").validated();
        assertFalse(partial.enabled());
        var original = new BankTransferSettings(true, "Bank", "Customer", "123", "QR", "public");
        var edited =
                new BankTransferEdit(true, null, null, null, "NEW", null)
                        .apply(original)
                        .validated();
        assertTrue(edited.enabled());
        assertEquals("Customer", edited.accountHolder());
        assertEquals("NEW", edited.qrImageUrl());
    }

    @Test
    void shopOwnsItsSlugAndOwnership() {
        var shop = Shop.create("owner", "Name", " My Shop ", "active", now);
        assertEquals("my-shop", shop.slug());
        assertThrows(DomainViolation.class, () -> shop.requireOwner("other"));
        assertThrows(DomainViolation.class, () -> shop.rename(" "));
        assertThrows(DomainViolation.class, () -> shop.changeStatus("unknown"));
    }
}
