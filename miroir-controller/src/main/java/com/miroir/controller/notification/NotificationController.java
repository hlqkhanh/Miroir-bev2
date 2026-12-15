package com.miroir.controller.notification;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.notification.NotificationSupport;
import com.miroir.controller.notification.response.NotificationListResponse;
import com.miroir.controller.notification.response.NotificationResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class NotificationController {

    private final NotificationSupport notifications;

    private final ResponseMapper responses;

    public NotificationController(
        NotificationSupport notifications,
        ResponseMapper responses
    ) {
        this.notifications = notifications;
        this.responses = responses;
    }

    @GetMapping("/api/notifications")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<NotificationListResponse> user(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(defaultValue = "50") int limit
    ) {
        var actor = principal.account();
        return responses.result(
            notifications.list("customer", actor.id(), limit),
            NotificationListResponse.class,
            200
        );
    }

    @GetMapping("/api/shop-notifications")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<NotificationListResponse> shop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestParam(defaultValue = "50") int limit
    ) {
        var actor = principal.account();
        return responses.result(
            notifications.list("shop", actor.id(), limit),
            NotificationListResponse.class,
            200
        );
    }

    @PatchMapping("/api/notifications/{id}/read")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<NotificationResponse> read(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var actor = principal.account();
        var notificationData = notifications.read("customer", actor.id(), id);
        NotificationResponse notificationResponse = responses.read(
            notificationData,
            NotificationResponse.class
        );
        return ResultUtil.data(notificationResponse);
    }

    @PatchMapping("/api/shop-notifications/{id}/read")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<NotificationResponse> readShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var actor = principal.account();
        var notificationData = notifications.read("shop", actor.id(), id);
        NotificationResponse notificationResponse = responses.read(
            notificationData,
            NotificationResponse.class
        );
        return ResultUtil.data(notificationResponse);
    }

    @GetMapping("/api/admin/notifications")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<NotificationListResponse> admin(
        @RequestParam(defaultValue = "50") int limit
    ) {
        return responses.result(
            notifications.list("admin", null, limit),
            NotificationListResponse.class,
            200
        );
    }

    @PatchMapping("/api/admin/notifications/{id}/read")
    @PreAuthorize("hasRole('ADMIN')")
    public ResultMessage<NotificationResponse> readAdmin(@PathVariable String id) {
        var notificationData = notifications.read("admin", null, id);
        NotificationResponse notificationResponse = responses.read(
            notificationData,
            NotificationResponse.class
        );
        return ResultUtil.data(notificationResponse);
    }
}
