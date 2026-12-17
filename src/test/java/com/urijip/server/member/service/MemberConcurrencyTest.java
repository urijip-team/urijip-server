package com.urijip.server.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.dto.request.LoginRequest;
import com.urijip.server.member.dto.request.ReissueRequest;
import com.urijip.server.member.dto.request.SignupRequest;
import com.urijip.server.member.dto.response.ReissueResponse;
import com.urijip.server.member.dto.response.SignupResponse;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 같은 요청이 동시에 두 번 오는 경우(버튼을 두 번 누름, 재전송). 각 요청이 트랜잭션을 커밋해야 하므로
// 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class MemberConcurrencyTest {

	private static final String EMAIL = "concurrent-member@example.com";

	@Autowired
	private AuthService authService;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM refresh_tokens WHERE user_id IN (SELECT id FROM users WHERE email = ?)", EMAIL);
		jdbcTemplate.update("DELETE FROM users WHERE email = ?", EMAIL);
	}

	@Test
	void signingUpTwiceAtOnceCreatesOneUserAndRejectsTheOther() throws Exception {
		SignupRequest request = new SignupRequest(EMAIL, "password123", "김엄마");

		List<Object> results = Concurrently.run(() -> authService.signup(request), () -> authService.signup(request));

		assertThat(results).filteredOn(SignupResponse.class::isInstance).hasSize(1);
		assertThat(results).filteredOn(result -> !(result instanceof SignupResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.EMAIL_DUPLICATED));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, EMAIL))
				.isEqualTo(1);
	}

	// 교착은 가끔만 나므로 여러 번 돌린다.
	@RepeatedTest(10)
	void reissuingWithSameTokenTwiceAtOnceIssuesOnlyOnce() throws Exception {
		authService.signup(new SignupRequest(EMAIL, "password123", "김엄마"));
		String refreshToken = authService.login(new LoginRequest(EMAIL, "password123")).refreshToken();
		ReissueRequest request = new ReissueRequest(refreshToken);

		List<Object> results = Concurrently.run(() -> authService.reissue(request), () -> authService.reissue(request));

		// 한 번 쓴 Refresh 토큰은 버리므로, 같은 토큰으로는 한쪽만 새 토큰을 받는다.
		assertThat(results).filteredOn(ReissueResponse.class::isInstance).hasSize(1);
		assertThat(results).filteredOn(result -> !(result instanceof ReissueResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_TOKEN));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM refresh_tokens WHERE user_id IN (SELECT id FROM users WHERE email = ?)",
				Integer.class, EMAIL)).isEqualTo(1);
	}

}
