package org.example.expert.domain.manager.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import java.time.LocalDateTime;

@Getter
@Entity
@NoArgsConstructor
@Table(name = "log")
public class ManagerRequestLog {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false)
    private Long todoId;
    @Column(nullable = false)
    private Long requesterId;
    @Column(nullable = false)
    private Long requestedManagerUserId;
    @Column(nullable = false)
    private LocalDateTime createdAt;

    public ManagerRequestLog(Long todoId, Long requesterId, Long requestedManagerUserId) {
        this.todoId = todoId;
        this.requesterId = requesterId;
        this.requestedManagerUserId = requestedManagerUserId;
        this.createdAt = LocalDateTime.now();
    }
}
