package com.urijip.server.location.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.location.dto.request.LocationSharingRequest;
import com.urijip.server.location.dto.request.LocationUpdateRequest;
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

// 위치 행이 아직 없는 회원에게 요청이 동시에 오는 경우(앱 첫 실행에 HTTP와 STOMP로 함께 보냄 등).
// 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LocationConcurrencyTest {

	@Autowired
	private LocationService locationService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User kid;

	@BeforeEach
	void setUp() {
		kid = userRepository.save(User.builder().email("first-location@example.com").password("encoded-password")
				.name("김첫째").build());
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM user_locations WHERE user_id = ?", kid.getId());
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", kid.getId());
	}

	@Test
	void firstLocationsSentAtOnceAreBothSaved() throws Exception {
		List<Object> results = Concurrently.run(() -> move("35.1595"), () -> move("35.1600"));

		assertThat(results).noneMatch(Throwable.class::isInstance);
		assertThat(jdbcTemplate.queryForObject("SELECT latitude FROM user_locations WHERE user_id = ?",
				BigDecimal.class, kid.getId())).isIn(new BigDecimal("35.1595000"), new BigDecimal("35.1600000"));
	}

	@Test
	void firstSharingChangesAtOnceAreBothApplied() throws Exception {
		List<Object> results = Concurrently.run(
				() -> locationService.changeSharing(kid.getId(), new LocationSharingRequest(false)),
				() -> locationService.changeSharing(kid.getId(), new LocationSharingRequest(false)));

		assertThat(results).noneMatch(Throwable.class::isInstance);
		assertThat(jdbcTemplate.queryForObject("SELECT sharing_enabled FROM user_locations WHERE user_id = ?",
				Boolean.class, kid.getId())).isFalse();
	}

	private Object move(String latitude) {
		locationService.updateMyLocation(kid.getId(),
				new LocationUpdateRequest(new BigDecimal(latitude), new BigDecimal("126.8526")));
		return latitude;
	}

}
