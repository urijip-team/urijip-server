package com.urijip.server.family.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.dto.request.FamilyJoinRequest;
import com.urijip.server.family.dto.response.FamilyResponse;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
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

// 두 요청이 각자 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않는다. 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FamilyJoinConcurrencyTest {

	@Autowired
	private FamilyService familyService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private List<User> users;

	private FamilyResponse kims;

	private FamilyResponse parks;

	private User kid;

	@BeforeEach
	void setUp() {
		User kimMom = saveUser("join-kim@example.com", "김엄마");
		User parkMom = saveUser("join-park@example.com", "박엄마");
		kid = saveUser("join-kid@example.com", "김첫째");
		users = List.of(kimMom, parkMom, kid);
		kims = familyService.create(kimMom.getId(), new FamilyCreateRequest("김씨네"));
		parks = familyService.create(parkMom.getId(), new FamilyCreateRequest("박씨네"));
	}

	@AfterEach
	void tearDown() {
		for (String sql : List.of("DELETE FROM family_members WHERE user_id = ?", "DELETE FROM families WHERE owner_id = ?",
				"DELETE FROM users WHERE id = ?")) {
			users.forEach(user -> jdbcTemplate.update(sql, user.getId()));
		}
	}

	@Test
	void joiningTwoFamiliesAtOnceLetsOnlyOneSucceed() throws Exception {
		List<Object> results = Concurrently.run(
				() -> familyService.join(kid.getId(), new FamilyJoinRequest(kims.inviteCode())),
				() -> familyService.join(kid.getId(), new FamilyJoinRequest(parks.inviteCode())));

		assertOneSucceededAndOneWasRejected(results);
	}

	@Test
	void creatingTwoFamiliesAtOnceLetsOnlyOneSucceed() throws Exception {
		List<Object> results = Concurrently.run(
				() -> familyService.create(kid.getId(), new FamilyCreateRequest("첫째네")),
				() -> familyService.create(kid.getId(), new FamilyCreateRequest("첫째네")));

		assertOneSucceededAndOneWasRejected(results);
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM families WHERE owner_id = ?", Integer.class,
				kid.getId())).isEqualTo(1);
	}

	private void assertOneSucceededAndOneWasRejected(List<Object> results) {
		assertThat(results).filteredOn(FamilyResponse.class::isInstance).hasSize(1);
		assertThat(results).filteredOn(result -> !(result instanceof FamilyResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.ALREADY_FAMILY_MEMBER));
		assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM family_members WHERE user_id = ?", Integer.class,
				kid.getId())).isEqualTo(1);
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder()
				.email(email)
				.password("encoded-password")
				.name(name)
				.build());
	}

}
