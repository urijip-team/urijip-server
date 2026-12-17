package com.urijip.server.family.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.dto.request.FamilyJoinRequest;
import com.urijip.server.family.dto.request.FamilyOwnerTransferRequest;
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

// 같은 멤버를 내보내거나 방장을 넘기는 요청이 겹치는 경우(버튼 두 번, 그 멤버가 동시에 나감).
// 어느 쪽이 먼저든 500 없이 한쪽만 이뤄지고, 방장은 늘 한 명이어야 한다.
// 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고, 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class FamilyMemberConcurrencyTest {

	@Autowired
	private FamilyService familyService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private User dad;

	private Long familyId;

	@BeforeEach
	void setUp() {
		mom = saveUser("member-mom@example.com", "김엄마");
		dad = saveUser("member-dad@example.com", "김아빠");
		FamilyResponse family = familyService.create(mom.getId(), new FamilyCreateRequest("우리집"));
		familyId = family.id();
		familyService.join(dad.getId(), new FamilyJoinRequest(family.inviteCode()));
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM family_members WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM families WHERE id = ?", familyId);
		List.of(mom, dad).forEach(user -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId()));
	}

	@RepeatedTest(3)
	void kickingSameMemberTwiceAtOnceRemovesOnceAndRejectsTheOther() throws Exception {
		List<Object> results = Concurrently.run(() -> kick(dad), () -> kick(dad));

		assertThat(results).filteredOn("kicked"::equals).hasSize(1);
		assertThat(results).filteredOn(result -> !"kicked".equals(result)).singleElement()
				.satisfies(result -> assertError(result, ErrorCode.FAMILY_MEMBER_NOT_FOUND));
		assertThat(memberCount()).isEqualTo(1);
	}

	@RepeatedTest(3)
	void memberLeavingWhileBeingKickedLeavesOnce() throws Exception {
		List<Object> results = Concurrently.run(() -> kick(dad), () -> {
			familyService.leaveFamily(dad.getId());
			return "left";
		});

		Object kicked = results.get(0);
		Object left = results.get(1);
		if ("kicked".equals(kicked)) {
			// 내보내기가 먼저다. 나가기는 가족이 없어 아무 일도 하지 않거나, 멤버를 확인한 뒤 내보내졌으면 FAMILY_NOT_MEMBER다.
			if (!"left".equals(left)) {
				assertError(left, ErrorCode.FAMILY_NOT_MEMBER);
			}
		} else {
			assertThat(left).isEqualTo("left");
			assertError(kicked, ErrorCode.FAMILY_MEMBER_NOT_FOUND);
		}
		assertThat(memberCount()).isEqualTo(1);
	}

	@RepeatedTest(3)
	void transferringOwnerToLeavingMemberKeepsExactlyOneOwner() throws Exception {
		List<Object> results = Concurrently.run(() -> {
			familyService.transferOwner(familyId, mom.getId(), new FamilyOwnerTransferRequest(dad.getId()));
			return "transferred";
		}, () -> {
			familyService.leaveFamily(dad.getId());
			return "left";
		});

		Object transferred = results.get(0);
		Object left = results.get(1);
		if ("left".equals(left)) {
			// 아빠가 먼저 나갔다. 없는 멤버에게는 넘길 수 없다.
			assertError(transferred, ErrorCode.FAMILY_MEMBER_NOT_FOUND);
		} else {
			// 방장을 먼저 넘겨받았다. 다른 멤버가 있으니 방장은 나갈 수 없다.
			assertThat(transferred).isEqualTo("transferred");
			assertError(left, ErrorCode.OWNER_CANNOT_LEAVE);
		}
		Long ownerId = jdbcTemplate.queryForObject("SELECT owner_id FROM families WHERE id = ?", Long.class,
				familyId);
		assertThat(jdbcTemplate.queryForList(
				"SELECT user_id FROM family_members WHERE family_id = ? AND role = 'OWNER'", Long.class, familyId))
				.containsExactly(ownerId);
	}

	private Object kick(User target) {
		familyService.removeMember(familyId, mom.getId(), target.getId());
		return "kicked";
	}

	private Integer memberCount() {
		return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM family_members WHERE family_id = ?", Integer.class,
				familyId);
	}

	private void assertError(Object result, ErrorCode errorCode) {
		assertThat(result).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.getErrorCode()).isEqualTo(errorCode));
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder().email(email).password("encoded-password").name(name).build());
	}

}
