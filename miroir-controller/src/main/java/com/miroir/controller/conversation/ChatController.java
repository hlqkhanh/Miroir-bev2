package com.miroir.controller.conversation;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.conversation.ChatSupport;
import com.miroir.application.conversation.command.OpenConversationCommand;
import com.miroir.application.conversation.command.SendMessageCommand;
import com.miroir.application.conversation.query.ConversationPageQuery;
import com.miroir.application.shared.*;
import com.miroir.controller.conversation.response.ConversationResponse;
import com.miroir.controller.conversation.response.ConversationsResultResponse;
import com.miroir.controller.conversation.response.MessageResultResponse;
import com.miroir.controller.conversation.response.MessagesResultResponse;
import com.miroir.controller.security.AuthenticatedAccount;
import com.miroir.controller.shared.*;
import com.miroir.controller.shared.input.RequestBinding;
import com.miroir.controller.shared.response.ResponseMapper;
import com.miroir.controller.shared.response.ResultMessage;
import com.miroir.controller.shared.response.ResultUtil;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;

@RestController
public class ChatController {

    private final ChatSupport chat;

    private final ResponseMapper responses;

    private final RequestRateLimits limits;

    public ChatController(
        ChatSupport chatSupport,
        ResponseMapper responseMapper,
        RequestRateLimits limits
    ) {
        chat = chatSupport;
        responses = responseMapper;
        this.limits = limits;
    }

    private ChatSupport.Actor limited(
        String type,
        AuthenticatedAccount principal,
        boolean opening
    ) {
        var actor = chat.actorForAccount(type, principal.id());
        limits.check(
            ("shop".equals(type) ? "shop-chat" : "chat") + (opening ? "-open" : "-send"),
            actor.id(),
            opening ? 10 : 30,
            60000
        );
        return actor;
    }

    @GetMapping("/api/chat/conversations")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<ConversationsResultResponse> listUser(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            ConversationPageQuery.class
        );
        var responsePayload = responses.payload(
            chat.conversations(chat.actorForAccount("user", principal.id()), query),
            ConversationsResultResponse.class
        );
        return ResultUtil.data(responsePayload);
    }

    @PostMapping("/api/chat/conversations")
    @PreAuthorize("hasRole('USER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ConversationResponse> openUser(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody OpenConversationCommand command
    ) {
        var conversationData = chat.open(limited("user", principal, true), command);
        ConversationResponse conversationResponse = responses.read(
            conversationData,
            ConversationResponse.class
        );
        return ResultUtil.data(conversationResponse, 201);
    }

    @GetMapping("/api/chat/conversations/{id}/messages")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<MessagesResultResponse> messagesUser(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            ConversationPageQuery.class
        );
        var responsePayload = responses.payload(
            chat.messages(chat.actorForAccount("user", principal.id()), id, query),
            MessagesResultResponse.class
        );
        return ResultUtil.data(responsePayload);
    }

    @PostMapping(value = "/api/chat/conversations/{id}/messages", consumes = "multipart/form-data")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<ResultMessage<MessageResultResponse>> sendUser(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            SendMessageCommand.class
        );
        var responsePayload = responses.payload(
            chat.send(
                limited("user", principal, false),
                id,
                requestCommand,
                files == null
                    ? List.of()
                    : files.stream().filter(f -> !f.isEmpty()).map(HttpUploads::file).toList()
            ),
            MessageResultResponse.class
        );
        int status = Boolean.TRUE.equals(responsePayload.duplicate) ? 200 : 201;
        var result = ResultUtil.data(responsePayload, status);

        return ResponseEntity.status(status).body(result);
    }

    @PostMapping(value = "/api/chat/conversations/{id}/messages", consumes = "application/json")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<ResultMessage<MessageResultResponse>> sendJsonUser(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        @RequestBody SendMessageCommand command
    ) {
        var responsePayload = responses.payload(
            chat.send(limited("user", principal, false), id, command, List.of()),
            MessageResultResponse.class
        );
        int status = Boolean.TRUE.equals(responsePayload.duplicate) ? 200 : 201;
        var result = ResultUtil.data(responsePayload, status);

        return ResponseEntity.status(status).body(result);
    }

    @PatchMapping("/api/chat/conversations/{id}/read")
    @PreAuthorize("hasRole('USER')")
    public ResultMessage<ConversationResponse> readUser(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var conversationData = chat.read(chat.actorForAccount("user", principal.id()), id);
        ConversationResponse conversationResponse = responses.read(
            conversationData,
            ConversationResponse.class
        );
        return ResultUtil.data(conversationResponse);
    }

    @GetMapping("/api/shop-chat/conversations")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ConversationsResultResponse> listShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            ConversationPageQuery.class
        );
        var responsePayload = responses.payload(
            chat.conversations(chat.actorForAccount("shop", principal.id()), query),
            ConversationsResultResponse.class
        );
        return ResultUtil.data(responsePayload);
    }

    @PostMapping("/api/shop-chat/conversations")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public ResultMessage<ConversationResponse> openShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @RequestBody OpenConversationCommand command
    ) {
        var conversationData = chat.open(limited("shop", principal, true), command);
        ConversationResponse conversationResponse = responses.read(
            conversationData,
            ConversationResponse.class
        );
        return ResultUtil.data(conversationResponse, 201);
    }

    @GetMapping("/api/shop-chat/conversations/{id}/messages")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<MessagesResultResponse> messagesShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        jakarta.servlet.http.HttpServletRequest queryInput
    ) {
        var query = RequestBinding.parameters(
            queryInput.getParameterMap(),
            ConversationPageQuery.class
        );
        var responsePayload = responses.payload(
            chat.messages(chat.actorForAccount("shop", principal.id()), id, query),
            MessagesResultResponse.class
        );
        return ResultUtil.data(responsePayload);
    }

    @PostMapping(
            value = "/api/shop-chat/conversations/{id}/messages",
            consumes = "multipart/form-data")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ResultMessage<MessageResultResponse>> sendShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        jakarta.servlet.http.HttpServletRequest formInput,
        @RequestPart(value = "images", required = false) List<MultipartFile> files
    ) {
        var requestCommand = RequestBinding.parameters(
            formInput.getParameterMap(),
            SendMessageCommand.class
        );
        var responsePayload = responses.payload(
            chat.send(
                limited("shop", principal, false),
                id,
                requestCommand,
                files == null
                    ? List.of()
                    : files.stream().filter(f -> !f.isEmpty()).map(HttpUploads::file).toList()
            ),
            MessageResultResponse.class
        );
        int status = Boolean.TRUE.equals(responsePayload.duplicate) ? 200 : 201;
        var result = ResultUtil.data(responsePayload, status);

        return ResponseEntity.status(status).body(result);
    }

    @PostMapping(
            value = "/api/shop-chat/conversations/{id}/messages",
            consumes = "application/json")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResponseEntity<ResultMessage<MessageResultResponse>> sendJsonShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id,
        @RequestBody SendMessageCommand command
    ) {
        var responsePayload = responses.payload(
            chat.send(limited("shop", principal, false), id, command, List.of()),
            MessageResultResponse.class
        );
        int status = Boolean.TRUE.equals(responsePayload.duplicate) ? 200 : 201;
        var result = ResultUtil.data(responsePayload, status);

        return ResponseEntity.status(status).body(result);
    }

    @PatchMapping("/api/shop-chat/conversations/{id}/read")
    @PreAuthorize("hasRole('SHOP_OWNER')")
    public ResultMessage<ConversationResponse> readShop(
        @AuthenticationPrincipal AuthenticatedAccount principal,
        @PathVariable String id
    ) {
        var conversationData = chat.read(chat.actorForAccount("shop", principal.id()), id);
        ConversationResponse conversationResponse = responses.read(
            conversationData,
            ConversationResponse.class
        );
        return ResultUtil.data(conversationResponse);
    }
}
