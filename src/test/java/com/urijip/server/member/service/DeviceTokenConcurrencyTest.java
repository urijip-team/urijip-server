package com.urijip.server.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.member.dto.request.DeviceTokenRequest;
import com.urijip.server.member.entity.Platform;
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

// 앱이 같은 토큰을 동시에 두 번 등록하는 경우(로그인 직후와 토큰 갱신 콜백 등). 각 요청이 트랜잭션을 커밋해야 하므로
// 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class DeviceTokenConcurrencyTest {

	private static final String TOKEN = "concurrent-fcm-token";

	@Autowired
	private DeviceTokenService deviceTokenService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private User dad;

	@BeforeEach
	void setUp() {
		mom = saveUser("token-mom@example.com", "김엄마");
		dad = saveUser("token-dad@example.com", "김아빠");
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM device_tokens WHERE fcm_token = ?", TOKEN);
		List.of(mom, dad).forEach(user -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId()));
	}

	@Test
	void registeringSameTokenTwiceAtOnceKeepsOneRow() throws Exception {
		DeviceTokenRequest request = new DeviceTokenRequest(TOKEN, Platform.ANDROID);

		List<Object> results = Concurrently.run(() -> register(mom, request), () -> register(mom, request));

		assertThat(results).noneMatch(Throwable.class::isInstance);
		assertThat(jdbcTemplate.queryForList("SELECT user_id FROM device_tokens WHERE fcm_token = ?", Long.class,
				TOKEN)).containsExactly(mom.getId());
	}

	@Test
	void registeringSameTokenForTwoUsersAtOnceLeavesItWithOneOfThem() throws Exception {
		DeviceTokenRequest request = new DeviceTokenRequest(TOKEN, Platform.IOS);

		List<Object> results = Concurrently.run(() -> register(mom, request), () -> register(dad, request));

		assertThat(results).noneMatch(Throwable.class::isInstance);
		assertThat(jdbcTemplate.queryForList("SELECT user_id FROM device_tokens WHERE fcm_token = ?", Long.class,
				TOKEN)).singleElement().isIn(mom.getId(), dad.getId());
	}

	private Object register(User user, DeviceTokenRequest request) {
		deviceTokenService.register(user.getId(), request);
		return user.getId();
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder().email(email).password("encoded-password").name(name).build());
	}

}
