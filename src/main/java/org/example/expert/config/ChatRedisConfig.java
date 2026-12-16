package org.example.expert.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.expert.domain.chat.service.RedisChatMessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;

@Configuration
@ConditionalOnProperty(name = "chat.redis.enabled", havingValue = "true")
public class ChatRedisConfig {
    public static final String CHAT_CHANNEL = "chat:messages";

    @Bean
    public ChannelTopic chatTopic() {
        return new ChannelTopic(CHAT_CHANNEL);
    }

    @Bean
    public RedisChatMessageListener chatMessageListener(ObjectMapper objectMapper,
                                                        SimpMessagingTemplate messagingTemplate) {
        return new RedisChatMessageListener(objectMapper, messagingTemplate);
    }

    @Bean
    public RedisMessageListenerContainer chatRedisListenerContainer(
            RedisConnectionFactory connectionFactory,
            RedisChatMessageListener chatMessageListener,
            ChannelTopic chatTopic
    ) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(chatMessageListener, chatTopic);
        return container;
    }
}
