package com.miroir.controller.conversation.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ChatMessageResponse extends ResponseDto {
    public String _id;
    public String clientMessageId;
    public ChatContextResponse context;
    public String conversationId;
    public String createdAt;
    public String id;
    public List<ChatImageResponse> images;
    public String senderId;
    public String senderType;
    public String text;
}
