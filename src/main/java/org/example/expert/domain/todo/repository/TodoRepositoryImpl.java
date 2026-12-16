package org.example.expert.domain.todo.repository;

import com.querydsl.jpa.impl.JPAQueryFactory;
import com.querydsl.core.types.Projections;
import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.JPAExpressions;
import lombok.RequiredArgsConstructor;
import org.example.expert.domain.todo.entity.Todo;
import org.example.expert.domain.todo.dto.response.TodoSearchResponse;
import org.example.expert.domain.manager.entity.QManager;
import org.example.expert.domain.comment.entity.QComment;
import org.example.expert.domain.user.entity.QUser;
import java.util.Optional;
import java.time.LocalDateTime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.support.PageableExecutionUtils;

import static org.example.expert.domain.todo.entity.QTodo.todo;

@RequiredArgsConstructor
public class TodoRepositoryImpl implements TodoRepositoryCustom {

    private final JPAQueryFactory queryFactory;

    @Override
    public Optional<Todo> findByIdWithUser(Long todoId) {
        QUser user = QUser.user;

        Todo result = queryFactory
                .selectFrom(todo)
                .leftJoin(todo.user, user).fetchJoin()
                .where(todo.id.eq(todoId))
                .fetchOne();

        return Optional.ofNullable(result);
    }

    @Override
    public Page<TodoSearchResponse> searchSummaries(String title, LocalDateTime startDate, LocalDateTime endDate,
                                                    String managerNickname, Pageable pageable) {
        QManager managerCount = new QManager("managerCount");
        QComment comment = QComment.comment;

        var query = queryFactory.select(Projections.constructor(TodoSearchResponse.class,
                        todo.id, todo.title,
                        JPAExpressions.select(managerCount.count()).from(managerCount).where(managerCount.todo.eq(todo)),
                        JPAExpressions.select(comment.count()).from(comment).where(comment.todo.eq(todo))))
                .from(todo)
                .where(titleContains(title), createdAtGoe(startDate), createdAtLoe(endDate),
                        managedByNickname(managerNickname))
                .orderBy(todo.createdAt.desc(), todo.id.desc())
                .offset(pageable.getOffset()).limit(pageable.getPageSize());

        var content = query.fetch();
        var countQuery = queryFactory.select(todo.count()).from(todo)
                .where(titleContains(title), createdAtGoe(startDate), createdAtLoe(endDate),
                        managedByNickname(managerNickname));
        return PageableExecutionUtils.getPage(content, pageable, countQuery::fetchOne);
    }

    private BooleanExpression titleContains(String title) {
        return title == null || title.isBlank() ? null : todo.title.containsIgnoreCase(title);
    }

    private BooleanExpression createdAtGoe(LocalDateTime startDate) {
        return startDate == null ? null : todo.createdAt.goe(startDate);
    }

    private BooleanExpression createdAtLoe(LocalDateTime endDate) {
        return endDate == null ? null : todo.createdAt.loe(endDate);
    }

    private BooleanExpression managedByNickname(String nickname) {
        if (nickname == null || nickname.isBlank()) return null;
        QManager manager = new QManager("managerFilter");
        QUser managerUser = new QUser("managerUserFilter");
        return JPAExpressions.selectOne()
                .from(manager)
                .join(manager.user, managerUser)
                .where(manager.todo.eq(todo), managerUser.nickname.containsIgnoreCase(nickname))
                .exists();
    }
}
