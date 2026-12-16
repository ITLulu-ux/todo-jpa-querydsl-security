package org.example.expert.domain.todo.service;

import jakarta.persistence.EntityManagerFactory;
import org.example.expert.domain.todo.dto.response.TodoResponse;
import org.example.expert.domain.todo.entity.Todo;
import org.example.expert.domain.todo.repository.TodoRepository;
import org.example.expert.domain.user.entity.User;
import org.example.expert.domain.user.enums.UserRole;
import org.example.expert.domain.user.repository.UserRepository;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 할 일 검색 목록이 작성자 수만큼 추가 쿼리를 내지 않는지(N+1) 확인한다. 고유한 weather 값으로 다른 테스트 데이터와 분리한다. */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class TodoListQueryCountTest {
    private static final int TODO_COUNT = 5;

    @Autowired TodoService todoService;
    @Autowired TodoRepository todoRepository;
    @Autowired UserRepository userRepository;
    @Autowired EntityManagerFactory entityManagerFactory;

    @Test
    void searchTodosLoadsAuthorsWithoutExtraQueries() {
        String weather = "Weather-" + UUID.randomUUID();
        for (int i = 0; i < TODO_COUNT; i++) {
            User user = userRepository.save(new User("n1-" + i + "-" + UUID.randomUUID() + "@test.com",
                    "writer" + i, "pw", UserRole.USER));
            todoRepository.save(new Todo("title" + i, "contents", weather, user));
        }

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();

        // 페이지 크기(2)보다 결과가 많아 목록 쿼리와 count 쿼리가 모두 실행되게 한다.
        Page<TodoResponse> result = todoService.getTodos(1, 2, weather, null, null);

        assertThat(result.getContent()).hasSize(2);
        assertThat(result.getTotalElements()).isEqualTo(TODO_COUNT);
        assertThat(result.getContent()).allSatisfy(todo -> assertThat(todo.getUser().getEmail()).isNotBlank());
        // 목록 1번 + count 1번. 작성자를 지연 로딩하면 여기에 행 수만큼 쿼리가 더해진다.
        assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
    }
}
