package org.example.expert.domain.chat.controller;

import lombok.RequiredArgsConstructor;
import org.example.expert.domain.chat.dto.ChatMessage;
import org.example.expert.domain.chat.service.ChatMessagePublisher;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import java.time.LocalDateTime;

@Controller
@RequiredArgsConstructor
public class ChatController {
    private final ChatMessagePublisher messagePublisher;

    @MessageMapping("/chat.send")
    public void send(@Payload ChatMessage incoming) {
        if (incoming == null || incoming.getContent() == null || incoming.getContent().isBlank()) return;
        String nickname = incoming.getNickname() == null || incoming.getNickname().isBlank()
                ? "익명" : incoming.getNickname().trim();
        String content = incoming.getContent().trim();
        if (content.length() > 1000) content = content.substring(0, 1000);
        messagePublisher.publish(new ChatMessage(nickname, content, LocalDateTime.now().toString()));
    }
}
