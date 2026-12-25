package com.collabeditor.collaborative_editor.config;

import com.collabeditor.collaborative_editor.security.JwtHandshakeHandler;
import com.collabeditor.collaborative_editor.security.JwtHandshakeInterceptor;
import com.collabeditor.collaborative_editor.security.StompAuthorizationInterceptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

/*
Client connects to:      ws://localhost:8080/ws?token=<JWT>     (JWT checked during the handshake)
Client subscribes to:    /topic/documents/{documentId}           (one "room" per document)
Client sends to:         /app/documents/{documentId}/update      (Yjs update -> persisted + broadcast)
                         /app/documents/{documentId}/awareness   (cursor/presence -> broadcast only)
Server broadcasts via:   Redis Pub/Sub -> every instance -> /topic/documents/{documentId}
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final JwtHandshakeInterceptor jwtHandshakeInterceptor;
    private final StompAuthorizationInterceptor stompAuthorizationInterceptor;
    private final String[] allowedOrigins;
    private final int maxMessageBytes;
    private TaskScheduler messageBrokerTaskScheduler;

    public WebSocketConfig(JwtHandshakeInterceptor jwtHandshakeInterceptor,
                           StompAuthorizationInterceptor stompAuthorizationInterceptor,
                           @Value("${collab.allowed-origins}") String[] allowedOrigins,
                           @Value("${collab.websocket.max-message-bytes}") int maxMessageBytes) {
        this.jwtHandshakeInterceptor = jwtHandshakeInterceptor;
        this.stompAuthorizationInterceptor = stompAuthorizationInterceptor;
        this.allowedOrigins = allowedOrigins;
        this.maxMessageBytes = maxMessageBytes;
    }

    @Autowired
    public void setMessageBrokerTaskScheduler(@Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler) {
        this.messageBrokerTaskScheduler = scheduler;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // In-memory broker per instance; instances are kept in sync through Redis Pub/Sub.
        // Heartbeats let both sides notice a dead connection within ~10s (important for offline detection).
        registry.enableSimpleBroker("/topic", "/queue")
                .setHeartbeatValue(new long[]{10000, 10000})
                .setTaskScheduler(messageBrokerTaskScheduler);
        registry.setApplicationDestinationPrefixes("/app");
        registry.setUserDestinationPrefix("/user");
        // Deliver messages to each client in the order they were published
        registry.setPreservePublishOrder(true);
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setHandshakeHandler(new JwtHandshakeHandler())
                .addInterceptors(jwtHandshakeInterceptor)
                .setAllowedOriginPatterns(allowedOrigins);
        // Deliberately NOT setPreserveReceiveOrder(true): its ordering decorator swallows exceptions
        // thrown by channel interceptors, so a rejected frame would never produce a STOMP ERROR.
        // Ordering isn't needed: Yjs updates commute, and the authorization interceptor runs on the
        // thread that reads the socket, so a SUBSCRIBE is always authorised before later SENDs.
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompAuthorizationInterceptor);
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        // Defaults (64KB in, 512KB buffered out) are too small for a pasted page or a reconnect diff
        registration.setMessageSizeLimit(maxMessageBytes);
        registration.setSendBufferSizeLimit(maxMessageBytes * 2);
    }

    /** Tomcat rejects WebSocket text messages over 8KB by default; raise it to match the STOMP limit. */
    @Bean
    public ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(maxMessageBytes);
        container.setMaxBinaryMessageBufferSize(maxMessageBytes);
        return container;
    }
}
