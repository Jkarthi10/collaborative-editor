package com.collabeditor.collaborative_editor.config;

import com.collabeditor.collaborative_editor.service.DocumentEventPublisher;
import com.collabeditor.collaborative_editor.service.DocumentEventSubscriber;
import io.lettuce.core.ClientOptions;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
public class RedisConfig {

    @Bean
    public RedisMessageListenerContainer redisMessageListenerContainer(RedisConnectionFactory connectionFactory,
                                                                       DocumentEventSubscriber subscriber) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(subscriber, new PatternTopic(DocumentEventPublisher.CHANNEL_PREFIX + "*"));
        // One relay thread keeps Redis' delivery order (the default executor starts a thread per message).
        container.setTaskExecutor(redisRelayExecutor());
        return container;
    }

    /**
     * While Redis is down, fail a publish immediately instead of queueing it and blocking the thread.
     * Otherwise a Redis outage would use up the WebSocket threads and disconnect everyone.
     */
    @Bean
    public LettuceClientOptionsBuilderCustomizer failFastWhenRedisIsDown() {
        return options -> options.disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS);
    }

    /**
     * defaultCandidate = false hides this bean from Spring Boot, which would otherwise see the only
     * executor in the application and run every WebSocket message on this single thread.
     */
    @Bean(defaultCandidate = false)
    public ThreadPoolTaskExecutor redisRelayExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setThreadNamePrefix("redis-relay-");
        executor.initialize();
        return executor;
    }
}
