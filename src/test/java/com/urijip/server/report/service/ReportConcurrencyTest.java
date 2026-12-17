package com.urijip.server.report.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.report.dto.request.ReportCreateRequest;
import com.urijip.server.report.dto.response.ReportResponse;
import com.urijip.server.report.entity.ReportTargetType;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 신고 버튼을 두 번 눌러 같은 신고가 동시에 오는 경우. 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고,
// 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReportConcurrencyTest {

	@Autowired
	private ReportService reportService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private User stranger;

	@BeforeEach
	void setUp() {
		mom = saveUser("report-mom@example.com", "김엄마");
		stranger = saveUser("report-stranger@example.com", "남");
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM reports WHERE reporter_id = ?", mom.getId());
		List.of(mom, stranger).forEach(user -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId()));
	}

	@Test
	void sameReportTwiceAtOnceIsSavedOnce() throws Exception {
		ReportCreateRequest request = new ReportCreateRequest(ReportTargetType.USER, stranger.getId(), "욕설");

		List<Object> results = Concurrently.run(() -> reportService.create(mom.getId(), request),
				() -> reportService.create(mom.getId(), request));

		assertThat(results).filteredOn(ReportResponse.class::isInstance).hasSize(1);
		assertThat(results).filteredOn(result -> !(result instanceof ReportResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ALREADY_REPORTED));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM reports WHERE reporter_id = ?", Integer.class,
				mom.getId())).isEqualTo(1);
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder().email(email).password("encoded-password").name(name).build());
	}

}
