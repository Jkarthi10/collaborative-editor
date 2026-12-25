package com.collabeditor.collaborative_editor.security;

import com.collabeditor.collaborative_editor.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Authenticates the WebSocket handshake (the HTTP Upgrade request) with the JWT.
 *
 * Browsers cannot set an Authorization header on a WebSocket handshake, so the token is passed
 * as a query parameter: ws://host/ws?token=... An invalid or missing token gets HTTP 401 and the
 * WebSocket is never opened.
 */
@Component
@RequiredArgsConstructor
public class JwtHandshakeInterceptor implements HandshakeInterceptor {

    public static final String PRINCIPAL_ATTRIBUTE = "principal";
    /** Documents this WebSocket session has been authorised for (filled on SUBSCRIBE). */
    public static final String AUTHORIZED_DOCUMENTS_ATTRIBUTE = "authorizedDocuments";

    private static final Logger log = LoggerFactory.getLogger(JwtHandshakeInterceptor.class);

    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        String token = UriComponentsBuilder.fromUri(request.getURI()).build()
                .getQueryParams().getFirst("token");

        Optional<String> email = jwtUtil.validateAndGetEmail(token)
                .filter(userRepository::existsByEmail);

        if (email.isEmpty()) {
            log.debug("Rejected WebSocket handshake: missing or invalid token");
            response.setStatusCode(HttpStatus.UNAUTHORIZED);
            return false;
        }

        attributes.put(PRINCIPAL_ATTRIBUTE, new UsernamePasswordAuthenticationToken(
                email.get(), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        attributes.put(AUTHORIZED_DOCUMENTS_ATTRIBUTE, ConcurrentHashMap.newKeySet());
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // nothing to do
    }
}
