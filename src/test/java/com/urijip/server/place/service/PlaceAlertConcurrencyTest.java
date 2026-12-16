package com.urijip.server.place.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.math.BigDecimal;
import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.dto.request.FamilyJoinRequest;
import com.urijip.server.family.dto.response.FamilyResponse;
import com.urijip.server.family.service.FamilyService;
import com.urijip.server.global.push.PushType;
import com.urijip.server.location.dto.request.LocationUpdateRequest;
import com.urijip.server.location.service.LocationService;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.notification.service.NotificationService;
import com.urijip.server.place.dto.request.PlaceCreateRequest;
import com.urijip.server.place.repository.PlacePresenceRepository;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

// 같은 회원의 위치가 동시에 두 번 들어오는 경우. 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고,
// 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceAlertConcurrencyTest {

	private static final BigDecimal LNG = new BigDecimal("126.8526");

	@Autowired
	private LocationService locationService;

	@Autowired
	private PlaceService placeService;

	@Autowired
	private PlacePresenceRepository placePresenceRepository;

	@Autowired
	private FamilyService familyService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoSpyBean
	private NotificationService notificationService;

	private User mom;

	private User kid;

	private Long familyId;

	@BeforeEach
	void setUp() {
		mom = saveUser("place-mom@example.com", "김엄마");
		kid = saveUser("place-kid@example.com", "김첫째");
		FamilyResponse family = familyService.create(mom.getId(), new FamilyCreateRequest("우리집"));
		familyService.join(kid.getId(), new FamilyJoinRequest(family.inviteCode()));
		familyId = family.id();
		placeService.create(familyId, mom.getId(), new PlaceCreateRequest("집", new BigDecimal("35.1595"), LNG, 100));
	}

	@AfterEach
	void tearDown() {
		List<Long> userIds = List.of(mom.getId(), kid.getId());
		userIds.forEach(id -> jdbcTemplate.update("DELETE FROM place_presences WHERE user_id = ?", id));
		jdbcTemplate.update("DELETE FROM places WHERE family_id = ?", familyId);
		for (String sql : List.of("DELETE FROM user_locations WHERE user_id = ?",
				"DELETE FROM family_members WHERE user_id = ?", "DELETE FROM families WHERE owner_id = ?",
				"DELETE FROM users WHERE id = ?")) {
			userIds.forEach(id -> jdbcTemplate.update(sql, id));
		}
	}

	@Test
	void arrivingTwiceAtOnceSavesBothLocationsAndAlertsOnce() throws Exception {
		// 위치 행을 미리 만들어 두어, 두 요청이 위치 행이 아닌 도착 기록에서만 겹치게 한다.
		moveKid("35.1700");

		List<Object> results = Concurrently.run(() -> moveKid("35.1595"), () -> moveKid("35.1596"));

		assertThat(results).noneMatch(Throwable.class::isInstance);
		assertThat(placePresenceRepository.findPlaceIdsByUserId(kid.getId())).hasSize(1);
		verify(notificationService, times(1)).send(anyCollection(),
				argThat(message -> message.type() == PushType.PLACE));
	}

	private Object moveKid(String latitude) {
		locationService.updateMyLocation(kid.getId(), new LocationUpdateRequest(new BigDecimal(latitude), LNG));
		return latitude;
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder().email(email).password("encoded-password").name(name).build());
	}

}
