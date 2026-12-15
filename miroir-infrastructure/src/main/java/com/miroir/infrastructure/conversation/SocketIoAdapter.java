package com.miroir.infrastructure.conversation;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.conversation.RealtimePort;
import com.miroir.application.identity.IdentitySupport;
import com.miroir.application.shared.JsonPort;
import com.socketio4j.socketio.*;

import java.util.List;

/** Socket.IO v4 namespace; deploy /socket.io through the same public ingress as HTTP. */
public final class SocketIoAdapter implements RealtimePort, AutoCloseable {
    private final SocketIOServer server;
    private final SocketIONamespace namespace;
    private final JsonPort json;
    private final boolean enabled;

    public SocketIoAdapter(
            IdentitySupport identity,
            JsonPort json,
            String host,
            int port,
            boolean enabled,
            String frontend) {
        this.json = json;
        this.enabled = enabled;
        var config = new Configuration();
        config.setHostname(host);
        config.setPort(port);
        config.setBossThreads(1);
        config.setWorkerThreads(2);
        config.setContext("/socket.io");
        config.setEnableCors(true);
        config.setAuthorizationListener(
                handshake ->
                        com.miroir.domain.shared.OriginPolicy.allowed(
                                        handshake.getHttpHeaders().get("Origin"), frontend)
                                ? AuthorizationResult.SUCCESSFUL_AUTHORIZATION
                                : AuthorizationResult.FAILED_AUTHORIZATION);
        server = new SocketIOServer(config);
        namespace = server.addNamespace("/chat");
        namespace.addAuthTokenListener(
                (auth, socket) -> {
                    try {
                        var data = obj(auth);
                        String role = text(data, "actorType");
                        if (!List.of("user", "shop").contains(role))
                            return new AuthTokenResult(false, m("message", "Unauthorized"));
                        var account =
                                identity.authenticate("Bearer " + text(data, "token"), role, false);
                        socket.set("actorType", role);
                        socket.set("actorId", account.id());
                        if (role.equals("shop")) {
                            identity.findOwnerShopId(account.id())
                                    .ifPresent(shopId -> socket.set("shopId", shopId));
                        }
                        return AuthTokenResult.AUTH_TOKEN_RESULT_SUCCESS;
                    } catch (RuntimeException e) {
                        return new AuthTokenResult(false, m("message", "Unauthorized"));
                    }
                });
        namespace.addConnectListener(
                socket -> {
                    String role = socket.get("actorType");
                    if (!"user".equals(role) && !"shop".equals(role)) {
                        socket.disconnect();
                        return;
                    }
                    String id = socket.get(role.equals("shop") ? "shopId" : "actorId");
                    if (id != null) socket.joinRoom(role + ":" + id);
                });
    }

    public void start() {
        if (enabled) server.start();
    }

    @Override
    public void emit(String room, String event, Object payload) {
        if (enabled)
            namespace.getRoomOperations(room).sendEvent(event, json.decode(json.encode(payload)));
    }

    @Override
    public void disconnect(String room) {
        for (var client : namespace.getRoomOperations(room).getClients()) client.disconnect();
    }

    @Override
    public void close() {
        if (enabled) server.stop();
    }
}
