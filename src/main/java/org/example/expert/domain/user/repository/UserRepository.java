package org.example.expert.domain.user.repository;

import org.example.expert.domain.user.entity.User;
import org.example.expert.domain.user.dto.response.UserNicknameResponse;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);
    @Query(value = "select new org.example.expert.domain.user.dto.response.UserNicknameResponse(u.id, u.nickname) " +
            "from User u where u.nickname = :nickname",
            countQuery = "select count(u) from User u where u.nickname = :nickname")
    Page<UserNicknameResponse> searchByNickname(@Param("nickname") String nickname, Pageable pageable);
}
