package com.miroir.controller.conversation.response;

import com.miroir.controller.shared.response.ResponseDto;

import java.util.List;

public final class ConversationsResultResponse extends ResponseDto {

    public List<ConversationResponse> conversations;

    public Number totalUnread;

    public String nextCursor;
}
