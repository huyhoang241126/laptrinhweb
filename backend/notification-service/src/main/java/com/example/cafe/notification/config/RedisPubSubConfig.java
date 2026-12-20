package com.example.cafe.notification.config;

import com.example.cafe.notification.service.SseHub;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;

/**
 * Subscribe kênh Redis pub/sub `rt:fanout` để hỗ trợ nhiều bản sao notification-service (B5.8, B8).
 */
@Configuration
public class RedisPubSubConfig {

    @Bean
    RedisMessageListenerContainer redisMessageListenerContainer(RedisConnectionFactory connectionFactory,
                                                                SseHub sseHub) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        MessageListener listener = (message, pattern) -> {
            String raw = new String(message.getBody(), StandardCharsets.UTF_8);
            sseHub.onFanoutMessage(raw);
        };
        container.addMessageListener(listener, new ChannelTopic(SseHub.FANOUT_CHANNEL));
        return container;
    }
}
