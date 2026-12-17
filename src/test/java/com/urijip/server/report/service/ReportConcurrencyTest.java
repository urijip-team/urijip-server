package com.urijip.server.report.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.Role;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.report.dto.request.AdminReportHandleRequest;
import com.urijip.server.report.dto.request.ReportAction;
import com.urijip.server.report.dto.request.ReportCreateRequest;
import com.urijip.server.report.dto.response.AdminReportResponse;
import com.urijip.server.report.dto.response.ReportResponse;
import com.urijip.server.report.entity.ReportTargetType;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

// 신고 버튼이나 관리자의 처리 버튼을 두 번 눌러 같은 요청이 동시에 오는 경우. 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고,
// 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ReportConcurrencyTest {

	@Autowired
	private ReportService reportService;

	@Autowired
	private AdminReportService adminReportService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private User dad;

	private User stranger;

	private User admin;

	@BeforeEach
	void setUp() {
		mom = saveUser("report-mom@example.com", "김엄마");
		dad = saveUser("report-dad@example.com", "김아빠");
		stranger = saveUser("report-stranger@example.com", "남");
		admin = User.builder().email("report-admin@example.com").password("encoded-password").name("관리자").build();
		ReflectionTestUtils.setField(admin, "role", Role.ADMIN);
		admin = userRepository.save(admin);
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM admin_logs WHERE admin_id = ?", admin.getId());
		jdbcTemplate.update("DELETE FROM reports WHERE target_id = ?", stranger.getId());
		List.of(mom, dad, stranger, admin).forEach(user -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId()));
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

	@Test
	void handlingSameReportTwiceAtOnceHandlesOnceAndRejectsTheOther() throws Exception {
		Long reportId = reportService
				.create(mom.getId(), new ReportCreateRequest(ReportTargetType.USER, stranger.getId(), "욕설")).reportId();
		AdminReportHandleRequest request = new AdminReportHandleRequest(ReportAction.REJECT);

		List<Object> results = Concurrently.run(() -> adminReportService.handle(reportId, admin.getId(), request),
				() -> adminReportService.handle(reportId, admin.getId(), request));

		assertThat(results).filteredOn(AdminReportResponse.class::isInstance).hasSize(1);
		assertThat(results).filteredOn(result -> !(result instanceof AdminReportResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REPORT_ALREADY_HANDLED));
		// 처리 기록도 한 번만 남는다.
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM admin_logs WHERE admin_id = ?", Integer.class,
				admin.getId())).isEqualTo(1);
	}

	@RepeatedTest(3)
	void suspendingThroughTwoReportsOfSameUserAtOnceHandlesBothOnce() throws Exception {
		// 같은 회원에 대한 신고 두 건을 두 관리자가 동시에 "회원 정지"로 처리한다. 먼저 처리한 쪽이 다른 신고도 함께 완료한다.
		Long momReport = reportService
				.create(mom.getId(), new ReportCreateRequest(ReportTargetType.USER, stranger.getId(), "욕설"))
				.reportId();
		Long dadReport = reportService
				.create(dad.getId(), new ReportCreateRequest(ReportTargetType.USER, stranger.getId(), "스팸"))
				.reportId();
		AdminReportHandleRequest request = new AdminReportHandleRequest(ReportAction.SUSPEND_USER);

		List<Object> results = Concurrently.run(() -> adminReportService.handle(momReport, admin.getId(), request),
				() -> adminReportService.handle(dadReport, admin.getId(), request));

		assertThat(results).filteredOn(AdminReportResponse.class::isInstance).hasSize(1);
		assertThat(results).filteredOn(result -> !(result instanceof AdminReportResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.REPORT_ALREADY_HANDLED));
		assertThat(jdbcTemplate.queryForList("SELECT status FROM reports WHERE target_id = ?", String.class,
				stranger.getId())).containsOnly("DONE");
		assertThat(jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class,
				stranger.getId())).isEqualTo("SUSPENDED");
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder().email(email).password("encoded-password").name(name).build());
	}

}
