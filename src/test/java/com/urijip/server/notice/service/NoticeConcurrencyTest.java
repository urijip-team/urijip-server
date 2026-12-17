package com.urijip.server.notice.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.Role;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.notice.dto.request.AdminNoticeCreateRequest;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

// 관리자가 공지 지우기를 두 번 누르는 경우. 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고,
// 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NoticeConcurrencyTest {

	@Autowired
	private AdminNoticeService adminNoticeService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User admin;

	@BeforeEach
	void setUp() {
		admin = User.builder().email("notice-admin@example.com").password("encoded-password").name("관리자").build();
		ReflectionTestUtils.setField(admin, "role", Role.ADMIN);
		admin = userRepository.save(admin);
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM admin_logs WHERE admin_id = ?", admin.getId());
		jdbcTemplate.update("DELETE FROM notices WHERE created_by = ?", admin.getId());
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", admin.getId());
	}

	@Test
	void deletingNoticeTwiceAtOnceDeletesOnceAndRejectsTheOther() throws Exception {
		Long noticeId = adminNoticeService
				.create(admin.getId(), new AdminNoticeCreateRequest("점검 안내", "내일 점검합니다.", false)).id();

		List<Object> results = Concurrently.run(() -> deleteNotice(noticeId), () -> deleteNotice(noticeId));

		assertThat(results).filteredOn("deleted"::equals).hasSize(1);
		assertThat(results).filteredOn(result -> !"deleted".equals(result)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.NOTICE_NOT_FOUND));
	}

	private Object deleteNotice(Long noticeId) {
		adminNoticeService.delete(noticeId, admin.getId());
		return "deleted";
	}

}
