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
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 혼자 남은 방장이 나가는(가족이 지워지는) 순간 다른 회원이 초대 코드로 들어오는 경우. 어느 쪽이 먼저든
// 500 없이 한쪽만 이뤄져야 한다. 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FamilyLeaveConcurrencyTest {

	@Autowired
	private FamilyService familyService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private User dad;

	private FamilyResponse family;

	@BeforeEach
	void setUp() {
		mom = saveUser("leave-mom@example.com", "김엄마");
		dad = saveUser("leave-dad@example.com", "김아빠");
		family = familyService.create(mom.getId(), new FamilyCreateRequest("우리집"));
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM chat_messages WHERE family_id = ?", family.id());
		jdbcTemplate.update("DELETE FROM family_members WHERE family_id = ?", family.id());
		jdbcTemplate.update("DELETE FROM families WHERE id = ?", family.id());
		List.of(mom, dad).forEach(user -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId()));
	}

	@RepeatedTest(3)
	void lastOwnerLeavingWhileSomeoneJoinsEndsInOneConsistentOutcome() throws Exception {
		List<Object> results = Concurrently.run(
				() -> {
					familyService.leaveFamily(mom.getId());
					return "left";
				},
				() -> familyService.join(dad.getId(), new FamilyJoinRequest(family.inviteCode())));

		Object left = results.get(0);
		Object joined = results.get(1);
		Integer families = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM families WHERE id = ?", Integer.class,
				family.id());
		if ("left".equals(left)) {
			// 방장이 먼저 나가 가족이 지워졌다. 들어오려던 회원은 없는 초대 코드를 받는다.
			assertError(joined, ErrorCode.INVITE_CODE_NOT_FOUND);
			assertThat(families).isZero();
		} else {
			// 회원이 먼저 들어왔다. 방장은 다른 멤버가 있어 나갈 수 없다.
			assertThat(joined).isInstanceOf(FamilyResponse.class);
			assertError(left, ErrorCode.OWNER_CANNOT_LEAVE);
			assertThat(families).isEqualTo(1);
		}
	}

	private void assertError(Object result, ErrorCode errorCode) {
		assertThat(result).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(errorCode));
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder().email(email).password("encoded-password").name(name).build());
	}

}
