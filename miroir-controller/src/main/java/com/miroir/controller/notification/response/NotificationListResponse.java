package com.miroir.controller.notification.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class NotificationListResponse extends ResponseDto {

    public List<NotificationResponse> notifications;

    public Number unreadCount;
}
