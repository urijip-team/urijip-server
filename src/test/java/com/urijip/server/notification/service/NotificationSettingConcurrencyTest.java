package com.urijip.server.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.notification.dto.request.NotificationSettingUpdateRequest;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 설정 행이 아직 없는 회원이 스위치 두 개를 빠르게 눌러 요청이 동시에 오는 경우.
// 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class NotificationSettingConcurrencyTest {

	@Autowired
	private NotificationSettingService notificationSettingService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	@BeforeEach
	void setUp() {
		mom = userRepository.save(User.builder().email("first-setting@example.com").password("encoded-password")
				.name("김엄마").build());
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM notification_settings WHERE user_id = ?", mom.getId());
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", mom.getId());
	}

	@Test
	void firstChangesAtOnceAreBothApplied() throws Exception {
		List<Object> results = Concurrently.run(
				() -> notificationSettingService.update(mom.getId(),
						new NotificationSettingUpdateRequest(false, null, null, null, null)),
				() -> notificationSettingService.update(mom.getId(),
						new NotificationSettingUpdateRequest(null, false, null, null, null)));

		assertThat(results).noneMatch(Throwable.class::isInstance);
		Map<String, Object> row = jdbcTemplate.queryForMap(
				"SELECT chat, schedule, allowance FROM notification_settings WHERE user_id = ?", mom.getId());
		assertThat(row).containsEntry("chat", false).containsEntry("schedule", false).containsEntry("allowance", true);
	}

}
