package com.collabeditor.collaborative_editor.security;

import com.collabeditor.collaborative_editor.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class JwtHandshakeInterceptorTest {

    private final JwtUtil jwtUtil = mock(JwtUtil.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final JwtHandshakeInterceptor interceptor = new JwtHandshakeInterceptor(jwtUtil, userRepository);

    @Test
    void validTokenOpensTheSocketWithThatUser() throws Exception {
        when(jwtUtil.validateAndGetEmail("good")).thenReturn(Optional.of("alice@example.com"));
        when(userRepository.existsByEmail("alice@example.com")).thenReturn(true);
        Map<String, Object> attributes = new HashMap<>();

        boolean accepted = handshake("token=good", new MockHttpServletResponse(), attributes);

        assertThat(accepted).isTrue();
        assertThat(((Principal) attributes.get(JwtHandshakeInterceptor.PRINCIPAL_ATTRIBUTE)).getName())
                .isEqualTo("alice@example.com");
        assertThat(attributes).containsKey(JwtHandshakeInterceptor.AUTHORIZED_DOCUMENTS_ATTRIBUTE);
    }

    @Test
    void missingTokenIsRejectedWith401() throws Exception {
        when(jwtUtil.validateAndGetEmail(null)).thenReturn(Optional.empty());
        MockHttpServletResponse response = new MockHttpServletResponse();

        boolean accepted = handshake(null, response, new HashMap<>());

        assertThat(accepted).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void invalidTokenIsRejected() throws Exception {
        when(jwtUtil.validateAndGetEmail("bad")).thenReturn(Optional.empty());

        assertThat(handshake("token=bad", new MockHttpServletResponse(), new HashMap<>())).isFalse();
    }

    @Test
    void tokenOfDeletedUserIsRejected() throws Exception {
        when(jwtUtil.validateAndGetEmail("orphan")).thenReturn(Optional.of("gone@example.com"));
        when(userRepository.existsByEmail("gone@example.com")).thenReturn(false);

        assertThat(handshake("token=orphan", new MockHttpServletResponse(), new HashMap<>())).isFalse();
    }

    private boolean handshake(String query, MockHttpServletResponse servletResponse, Map<String, Object> attributes)
            throws Exception {
        MockHttpServletRequest servletRequest = new MockHttpServletRequest("GET", "/ws");
        servletRequest.setQueryString(query);
        ServletServerHttpResponse response = new ServletServerHttpResponse(servletResponse);
        boolean result = interceptor.beforeHandshake(new ServletServerHttpRequest(servletRequest), response, null, attributes);
        response.flush();
        return result;
    }
}
