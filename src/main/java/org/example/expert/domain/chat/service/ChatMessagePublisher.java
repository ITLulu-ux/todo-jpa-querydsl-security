package org.example.expert.domain.chat.service;

import org.example.expert.domain.chat.dto.ChatMessage;

public interface ChatMessagePublisher {
    void publish(ChatMessage message);
}
