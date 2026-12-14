package org.example.expert.domain.manager.service;

import lombok.RequiredArgsConstructor;
import org.example.expert.domain.manager.entity.ManagerRequestLog;
import org.example.expert.domain.manager.repository.ManagerRequestLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ManagerRequestLogService {
    private final ManagerRequestLogRepository repository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(long todoId, long requesterId, long requestedManagerUserId) {
        repository.saveAndFlush(new ManagerRequestLog(todoId, requesterId, requestedManagerUserId));
    }
}
