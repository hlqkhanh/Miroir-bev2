package com.miroir.controller.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.*;

import java.util.*;
import java.util.stream.Stream;

class BearerAccountAuthenticationProviderTest {
    @TestFactory
    Stream<DynamicTest> allProfilesPreserveClaimsAndSigningKeySelection() {
        return Arrays.stream(AccountRole.values())
                .map(
                        role ->
                                DynamicTest.dynamicTest(
                                        role.name(),
                                        () -> {
                                            var fixture = new SecurityFixture();
                                            var provider =
                                                    new BearerAccountAuthenticationProvider(
                                                            fixture.identity());
                                            var token =
                                                    new BearerAccountToken(
                                                            "Bearer " + role.accountType(), role);
                                            var result = provider.authenticate(token);
                                            var principal =
                                                    (AuthenticatedAccount) result.getPrincipal();
                                            assertTrue(result.isAuthenticated());
                                            assertEquals(role, principal.role());
                                            assertEquals(
                                                    role.accountType() + "-id", principal.id());
                                            assertEquals(
                                                    List.of(role.authority()),
                                                    result.getAuthorities().stream()
                                                            .map(Object::toString)
                                                            .toList());
                                            assertEquals(
                                                    role == AccountRole.ADMIN, fixture.lastAdmin);
                                            assertEquals(1, fixture.verifications);
                                            assertNull(token.getCredentials());
                                            assertNull(result.getCredentials());
                                            assertTrue(principal.account().getClass().isRecord());
                                            assertEquals("active", principal.account().status());
                                            assertFalse(
                                                    Arrays.stream(
                                                                    principal
                                                                            .account()
                                                                            .getClass()
                                                                            .getRecordComponents())
                                                            .anyMatch(
                                                                    component ->
                                                                            component
                                                                                    .getName()
                                                                                    .toLowerCase(
                                                                                            Locale
                                                                                                    .ROOT)
                                                                                    .contains(
                                                                                            "password")));
                                            assertFalse(
                                                    principal.toString().contains("hash-must-not"));
                                        }));
    }

    @TestFactory
    Stream<DynamicTest> malformedBearerHeadersKeepExistingMessages() {
        return Arrays.stream(AccountRole.values())
                .flatMap(
                        role ->
                                Arrays.asList(null, "", "Basic user", "Bearer ", "bearer user")
                                        .stream()
                                        .map(
                                                header ->
                                                        DynamicTest.dynamicTest(
                                                                role + " header=" + header,
                                                                () -> {
                                                                    var fixture =
                                                                            new SecurityFixture();
                                                                    var failure =
                                                                            assertThrows(
                                                                                    BearerAccountAuthenticationProvider
                                                                                            .Failure
                                                                                            .class,
                                                                                    () ->
                                                                                            new BearerAccountAuthenticationProvider(
                                                                                                            fixture
                                                                                                                    .identity())
                                                                                                    .authenticate(
                                                                                                            new BearerAccountToken(
                                                                                                                    header,
                                                                                                                    role)));
                                                                    assertEquals(
                                                                            401,
                                                                            failure.failure()
                                                                                    .status());
                                                                    assertEquals(
                                                                            role
                                                                                            == AccountRole
                                                                                                    .ADMIN
                                                                                    ? "Admin bearer"
                                                                                          + " token"
                                                                                          + " is required."
                                                                                    : role
                                                                                                    == AccountRole
                                                                                                            .USER
                                                                                            ? "User bearer"
                                                                                                  + " token"
                                                                                                  + " is required."
                                                                                            : "Bearer"
                                                                                                  + " token"
                                                                                                  + " is required.",
                                                                            failure.getMessage());
                                                                    assertEquals(
                                                                            0,
                                                                            fixture.verifications);
                                                                })));
    }

    @TestFactory
    Stream<DynamicTest> expiredTokensKeepProfileSpecificErrors() {
        return Arrays.stream(AccountRole.values())
                .map(
                        role ->
                                DynamicTest.dynamicTest(
                                        role.name(),
                                        () -> {
                                            var fixture = new SecurityFixture();
                                            var failure =
                                                    assertThrows(
                                                            BearerAccountAuthenticationProvider
                                                                    .Failure.class,
                                                            () ->
                                                                    new BearerAccountAuthenticationProvider(
                                                                                    fixture
                                                                                            .identity())
                                                                            .authenticate(
                                                                                    new BearerAccountToken(
                                                                                            "Bearer"
                                                                                                + " expired",
                                                                                            role)));
                                            assertEquals(
                                                    role == AccountRole.ADMIN
                                                            ? "Invalid or expired admin token."
                                                            : role == AccountRole.USER
                                                                    ? "Invalid or expired user"
                                                                            + " token."
                                                                    : "Invalid or expired token.",
                                                    failure.getMessage());
                                        }));
    }

    @TestFactory
    Stream<DynamicTest> accountStatusAndDeletionAreCheckedOnEveryRequest() {
        return Arrays.stream(AccountRole.values())
                .map(
                        role ->
                                DynamicTest.dynamicTest(
                                        role.name(),
                                        () -> {
                                            var fixture = new SecurityFixture();
                                            var provider =
                                                    new BearerAccountAuthenticationProvider(
                                                            fixture.identity());
                                            provider.authenticate(
                                                    new BearerAccountToken(
                                                            "Bearer " + role.accountType(), role));
                                            fixture.accounts
                                                    .get(role.accountType())
                                                    .put("status", "inactive");
                                            assertThrows(
                                                    BearerAccountAuthenticationProvider.Failure
                                                            .class,
                                                    () ->
                                                            provider.authenticate(
                                                                    new BearerAccountToken(
                                                                            "Bearer "
                                                                                    + role
                                                                                            .accountType(),
                                                                            role)));
                                            fixture.accounts.remove(role.accountType());
                                            assertThrows(
                                                    BearerAccountAuthenticationProvider.Failure
                                                            .class,
                                                    () ->
                                                            provider.authenticate(
                                                                    new BearerAccountToken(
                                                                            "Bearer "
                                                                                    + role
                                                                                            .accountType(),
                                                                            role)));
                                        }));
    }
}
