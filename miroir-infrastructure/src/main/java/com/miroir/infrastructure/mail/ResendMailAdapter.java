package com.miroir.infrastructure.mail;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.identity.ResetMailPort;
import com.miroir.application.shared.*;
import java.nio.file.*;
import java.util.*;

public final class ResendMailAdapter implements ResetMailPort {
    private final HttpPort http;
    private final JsonPort json;
    private final String apiKey, from;
    private final Path testMailbox;

    public ResendMailAdapter(
            HttpPort http, JsonPort json, String apiKey, String from, Path testMailbox) {
        this.http = http;
        this.json = json;
        this.apiKey = apiKey;
        this.from = from;
        this.testMailbox = testMailbox;
    }

    public void send(String email, String otp, String accountType, int ttl) {
        if (testMailbox != null) {
            try {
                Files.createDirectories(testMailbox.toAbsolutePath().getParent());
                Files.writeString(
                        testMailbox,
                        json.encode(m("to", List.of(email), "otp", otp, "sentAt", now())));
                return;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }
        if (apiKey == null || apiKey.isBlank())
            throw new ApiFailure(
                    503, "Email delivery is not configured. Set RESEND_API_KEY on the server.");
        String label = "shop_owner".equals(accountType) ? "shop owner" : "customer";
        String text =
                "Your MIROIR "
                        + label
                        + " password reset code is "
                        + otp
                        + ". It expires in "
                        + ttl
                        + " minutes. If you did not request this, you can ignore this email.";
        String html =
                "<div style=\"font-family:Arial,sans-serif\"><h1>Reset your password</h1><p>Use this"
                        + " verification code for your "
                        + label
                        + " account. It expires in "
                        + ttl
                        + " minutes.</p><strong>"
                        + otp
                        + "</strong><p>If you did not request a password reset, you can safely ignore this"
                        + " email.</p></div>";
        try {
            http.request(
                    "POST",
                    "https://api.resend.com/emails",
                    Map.of("Authorization", "Bearer " + apiKey),
                    m(
                            "from",
                            from,
                            "to",
                            List.of(email),
                            "subject",
                            "Your MIROIR password reset code",
                            "text",
                            text,
                            "html",
                            html),
                    15);
        } catch (Exception e) {
            throw new ApiFailure(
                    502, "We could not send the reset email. Please try again shortly.");
        }
    }
}
