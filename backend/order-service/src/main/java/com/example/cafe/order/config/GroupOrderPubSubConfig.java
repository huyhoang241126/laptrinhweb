package com.example.cafe.order.config;

import com.example.cafe.order.service.GroupOrderSseHub;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

import java.nio.charset.StandardCharsets;

/**
 * Subscribe kênh Redis pub/sub `rt:group` để đồng bộ SSE đơn nhóm đa bản sao (B6.5).
 */
@Configuration
public class GroupOrderPubSubConfig {

    @Bean
    RedisMessageListenerContainer groupOrderRedisMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            GroupOrderSseHub groupOrderSseHub) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        MessageListener listener = (message, pattern) -> {
            String raw = new String(message.getBody(), StandardCharsets.UTF_8);
            groupOrderSseHub.onPubSubMessage(raw);
        };
        container.addMessageListener(listener, new ChannelTopic(GroupOrderSseHub.PUBSUB_CHANNEL));
        return container;
    }
}
