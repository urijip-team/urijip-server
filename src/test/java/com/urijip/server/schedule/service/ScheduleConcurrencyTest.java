package com.urijip.server.schedule.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.OffsetDateTime;
import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.service.FamilyService;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.schedule.dto.request.ScheduleCreateRequest;
import com.urijip.server.schedule.dto.request.TodoCreateRequest;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 지우기 버튼을 두 번 누르는 경우. 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ScheduleConcurrencyTest {

	@Autowired
	private ScheduleService scheduleService;

	@Autowired
	private TodoService todoService;

	@Autowired
	private FamilyService familyService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private Long familyId;

	@BeforeEach
	void setUp() {
		mom = userRepository.save(User.builder().email("schedule-mom@example.com").password("encoded-password")
				.name("김엄마").build());
		familyId = familyService.create(mom.getId(), new FamilyCreateRequest("우리집")).id();
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update(
				"DELETE FROM schedule_participants WHERE schedule_id IN (SELECT id FROM schedules WHERE family_id = ?)",
				familyId);
		jdbcTemplate.update("DELETE FROM schedules WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM todos WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM family_members WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM families WHERE id = ?", familyId);
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", mom.getId());
	}

	@Test
	void deletingScheduleTwiceAtOnceDeletesOnceAndRejectsTheOther() throws Exception {
		OffsetDateTime startAt = OffsetDateTime.parse("2026-12-24T18:00:00+09:00");
		Long scheduleId = scheduleService.create(familyId, mom.getId(),
				new ScheduleCreateRequest("가족 저녁", null, startAt, startAt.plusHours(2), false, List.of(mom.getId())))
				.id();

		List<Object> results = Concurrently.run(() -> {
			scheduleService.delete(scheduleId, mom.getId());
			return "deleted";
		}, () -> {
			scheduleService.delete(scheduleId, mom.getId());
			return "deleted";
		});

		assertOneDeleted(results, ErrorCode.SCHEDULE_NOT_FOUND);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM schedules WHERE id = ?", Integer.class,
				scheduleId)).isZero();
	}

	@Test
	void deletingTodoTwiceAtOnceDeletesOnceAndRejectsTheOther() throws Exception {
		Long todoId = todoService.create(familyId, mom.getId(), new TodoCreateRequest("장보기", null, null)).id();

		List<Object> results = Concurrently.run(() -> {
			todoService.delete(todoId, mom.getId());
			return "deleted";
		}, () -> {
			todoService.delete(todoId, mom.getId());
			return "deleted";
		});

		assertOneDeleted(results, ErrorCode.TODO_NOT_FOUND);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM todos WHERE id = ?", Integer.class, todoId))
				.isZero();
	}

	private void assertOneDeleted(List<Object> results, ErrorCode notFound) {
		assertThat(results).filteredOn("deleted"::equals).hasSize(1);
		assertThat(results).filteredOn(result -> !"deleted".equals(result)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(notFound));
	}

}
