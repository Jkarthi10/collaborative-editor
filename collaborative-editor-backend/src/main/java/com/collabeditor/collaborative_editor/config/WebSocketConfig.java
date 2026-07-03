package com.collabeditor.collaborative_editor.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry){

        //prefix for message from server to client
        //client subscribe to this prefix to receive messages from server
        // /topic/room/abc
        registry.enableSimpleBroker("/topic");

        //prefix for message from client to server
        //client send message to this prefix to send message to server
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry){

        //this is the url clients connect to via websocket

        registry.addEndpoint("/ws")
                .setAllowedOriginPatterns("*")
                .withSockJS(); //sockJS as fallback for browsers that don't support websocket
    }
}


/*
Client connects to:
ws://localhost:8080/ws

Client subscribes to:
/topic/room/{roomCode}     ← listens for updates in this room

Client sends edits to:
/app/edit                  ← server receives and processes

Server broadcasts to:
/topic/room/{roomCode}     ← all subscribers in room get the update
 */