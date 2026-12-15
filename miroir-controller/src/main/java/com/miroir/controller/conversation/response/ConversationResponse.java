package com.miroir.controller.conversation.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class ConversationResponse extends ResponseDto {
    public ConversationCounterpartResponse counterpart;
    public String createdAt;
    public String id;
    public ConversationLastMessageResponse lastMessage;
    public String lastMessageAt;
    public String shopId;
    public String shopLastReadAt;
    public Number unreadCount;
    public String updatedAt;
    public String userId;
    public String userLastReadAt;
}
