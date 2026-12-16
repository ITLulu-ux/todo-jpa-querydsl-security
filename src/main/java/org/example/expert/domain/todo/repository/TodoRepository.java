package org.example.expert.domain.todo.repository;

import org.example.expert.domain.todo.entity.Todo;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface TodoRepository extends JpaRepository<Todo, Long>, TodoRepositoryCustom {

    @Query("SELECT t FROM Todo t LEFT JOIN FETCH t.user u ORDER BY t.modifiedAt DESC")
    Page<Todo> findAllByOrderByModifiedAtDesc(Pageable pageable);

    // 응답에 작성자 이메일이 필요하므로 작성자를 fetch join 해 N+1 을 막는다.
    // fetch join 은 count 쿼리에 쓸 수 없어 countQuery 를 따로 지정한다.
    @Query(value = """
        SELECT t FROM Todo t
        LEFT JOIN FETCH t.user u
        WHERE (:weather IS NULL OR t.weather = :weather)
        AND (:startDate IS NULL OR t.modifiedAt >= :startDate)
        AND (:endDate IS NULL OR t.modifiedAt <= :endDate)
        ORDER BY t.modifiedAt DESC
        """,
        countQuery = """
        SELECT COUNT(t) FROM Todo t
        WHERE (:weather IS NULL OR t.weather = :weather)
        AND (:startDate IS NULL OR t.modifiedAt >= :startDate)
        AND (:endDate IS NULL OR t.modifiedAt <= :endDate)
        """)
    Page<Todo> searchTodos(
            @Param("weather") String weather,
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate,
            Pageable pageable
    );
}
