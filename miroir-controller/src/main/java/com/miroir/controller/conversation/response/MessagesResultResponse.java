package com.miroir.controller.conversation.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class MessagesResultResponse extends ResponseDto {

    public List<ChatMessageResponse> messages;

    public String nextCursor;

    public Boolean hasMore;

    public ConversationResponse conversation;
}
