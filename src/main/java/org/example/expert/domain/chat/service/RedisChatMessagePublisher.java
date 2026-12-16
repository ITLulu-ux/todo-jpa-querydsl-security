package org.example.expert.domain.chat.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.example.expert.config.ChatRedisConfig;
import org.example.expert.domain.chat.dto.ChatMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "chat.redis.enabled", havingValue = "true")
public class RedisChatMessagePublisher implements ChatMessagePublisher {
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public void publish(ChatMessage message) {
        try {
            redisTemplate.convertAndSend(ChatRedisConfig.CHAT_CHANNEL, objectMapper.writeValueAsString(message));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Chat message could not be encoded", exception);
        }
    }
}
