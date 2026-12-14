package org.example.expert.domain.manager.repository;

import org.example.expert.domain.manager.entity.ManagerRequestLog;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManagerRequestLogRepository extends JpaRepository<ManagerRequestLog, Long> { }
