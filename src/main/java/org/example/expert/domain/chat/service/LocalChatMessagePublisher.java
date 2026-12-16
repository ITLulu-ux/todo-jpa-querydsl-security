package org.example.expert.domain.chat.service;

import lombok.RequiredArgsConstructor;
import org.example.expert.domain.chat.dto.ChatMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "chat.redis.enabled", havingValue = "false", matchIfMissing = true)
public class LocalChatMessagePublisher implements ChatMessagePublisher {
    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public void publish(ChatMessage message) {
        messagingTemplate.convertAndSend("/topic/chat", message);
    }
}
