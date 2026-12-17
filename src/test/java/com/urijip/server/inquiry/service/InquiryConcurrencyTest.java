package com.urijip.server.inquiry.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.inquiry.dto.request.AdminInquiryAnswerRequest;
import com.urijip.server.inquiry.dto.request.InquiryCreateRequest;
import com.urijip.server.inquiry.dto.response.AdminInquiryResponse;
import com.urijip.server.member.entity.Role;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

// 관리자가 답변 버튼을 두 번 누르거나 두 관리자가 동시에 답변하는 경우. 각 요청이 트랜잭션을 커밋해야 하므로
// 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class InquiryConcurrencyTest {

	@Autowired
	private InquiryService inquiryService;

	@Autowired
	private AdminInquiryService adminInquiryService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private User admin;

	@BeforeEach
	void setUp() {
		mom = userRepository.save(User.builder().email("inquiry-mom@example.com").password("encoded-password")
				.name("김엄마").build());
		admin = User.builder().email("inquiry-admin@example.com").password("encoded-password").name("관리자").build();
		ReflectionTestUtils.setField(admin, "role", Role.ADMIN);
		admin = userRepository.save(admin);
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM admin_logs WHERE admin_id = ?", admin.getId());
		jdbcTemplate.update("DELETE FROM inquiries WHERE user_id = ?", mom.getId());
		List.of(mom, admin).forEach(user -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId()));
	}

	@Test
	void answeringTwiceAtOnceKeepsFirstAnswerAndRejectsTheOther() throws Exception {
		Long inquiryId = inquiryService.create(mom.getId(), new InquiryCreateRequest("로그인", "로그인이 안 돼요")).id();

		List<Object> results = Concurrently.run(
				() -> adminInquiryService.answer(inquiryId, admin.getId(), new AdminInquiryAnswerRequest("답변 1")),
				() -> adminInquiryService.answer(inquiryId, admin.getId(), new AdminInquiryAnswerRequest("답변 2")));

		assertThat(results).filteredOn(AdminInquiryResponse.class::isInstance).singleElement()
				.isInstanceOfSatisfying(AdminInquiryResponse.class, answered -> assertThat(jdbcTemplate
						.queryForObject("SELECT answer FROM inquiries WHERE id = ?", String.class, inquiryId))
						.isEqualTo(answered.answer()));
		assertThat(results).filteredOn(result -> !(result instanceof AdminInquiryResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INQUIRY_ALREADY_ANSWERED));
	}

}
