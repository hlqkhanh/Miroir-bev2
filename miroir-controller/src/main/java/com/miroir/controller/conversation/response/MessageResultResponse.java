package com.miroir.controller.conversation.response;

import com.miroir.controller.shared.response.ResponseDto;

public final class MessageResultResponse extends ResponseDto {

    public Boolean duplicate;

    public ConversationResponse conversation;

    public ChatMessageResponse message;
}
