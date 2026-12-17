package com.urijip.server.place.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.service.FamilyService;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.place.dto.request.PlaceCreateRequest;
import com.urijip.server.place.dto.response.PlaceResponse;
import com.urijip.server.place.entity.Place;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 장소를 동시에 추가하거나 지우는 경우. 각 요청이 트랜잭션을 커밋해야 하므로
// 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class PlaceConcurrencyTest {

	@Autowired
	private PlaceService placeService;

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
		mom = userRepository.save(User.builder().email("limit-mom@example.com").password("encoded-password")
				.name("김엄마").build());
		familyId = familyService.create(mom.getId(), new FamilyCreateRequest("우리집")).id();
		for (int i = 0; i < Place.MAX_PLACES_PER_FAMILY - 1; i++) {
			placeService.create(familyId, mom.getId(), place("장소 " + i));
		}
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM place_presences WHERE place_id IN (SELECT id FROM places WHERE family_id = ?)", familyId);
		jdbcTemplate.update("DELETE FROM places WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM family_members WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM families WHERE id = ?", familyId);
		jdbcTemplate.update("DELETE FROM users WHERE id = ?", mom.getId());
	}

	@Test
	void lastSlotIsTakenByOnlyOneOfTwoConcurrentCreations() throws Exception {
		List<Object> results = Concurrently.run(() -> placeService.create(familyId, mom.getId(), place("학교")),
				() -> placeService.create(familyId, mom.getId(), place("회사")));

		assertThat(results).filteredOn(PlaceResponse.class::isInstance).hasSize(1);
		assertThat(results).filteredOn(result -> !(result instanceof PlaceResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PLACE_LIMIT_EXCEEDED));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM places WHERE family_id = ?", Integer.class,
				familyId)).isEqualTo(Place.MAX_PLACES_PER_FAMILY);
	}

	@Test
	void deletingPlaceTwiceAtOnceDeletesOnceAndRejectsTheOther() throws Exception {
		Long placeId = placeService.create(familyId, mom.getId(), place("학교")).id();

		List<Object> results = Concurrently.run(() -> deletePlace(placeId), () -> deletePlace(placeId));

		assertThat(results).filteredOn("deleted"::equals).hasSize(1);
		assertThat(results).filteredOn(result -> !"deleted".equals(result)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PLACE_NOT_FOUND));
	}

	private Object deletePlace(Long placeId) {
		placeService.delete(placeId, mom.getId());
		return "deleted";
	}

	private PlaceCreateRequest place(String name) {
		return new PlaceCreateRequest(name, new BigDecimal("35.1595"), new BigDecimal("126.8526"), 100);
	}

}
