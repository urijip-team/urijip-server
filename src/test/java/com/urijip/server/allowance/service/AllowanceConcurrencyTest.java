package com.urijip.server.allowance.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.allowance.dto.request.AllowanceCreateRequest;
import com.urijip.server.allowance.dto.request.AllowanceStatusRequest;
import com.urijip.server.allowance.entity.AllowanceStatus;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.dto.request.FamilyJoinRequest;
import com.urijip.server.family.dto.response.FamilyResponse;
import com.urijip.server.family.service.FamilyService;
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
class AllowanceConcurrencyTest {

	@Autowired
	private AllowanceService allowanceService;

	@Autowired
	private FamilyService familyService;

	@Autowired
	private UserRepository userRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private User mom;

	private User kid;

	private Long familyId;

	@BeforeEach
	void setUp() {
		mom = saveUser("concurrency-mom@example.com", "김엄마");
		kid = saveUser("concurrency-kid@example.com", "김첫째");
		FamilyResponse family = familyService.create(mom.getId(), new FamilyCreateRequest("우리집"));
		familyService.join(kid.getId(), new FamilyJoinRequest(family.inviteCode()));
		familyId = family.id();
	}

	@AfterEach
	void tearDown() {
		for (String sql : List.of("DELETE FROM allowance_requests WHERE family_id = ?",
				"DELETE FROM chat_messages WHERE family_id = ?", "DELETE FROM family_members WHERE family_id = ?",
				"DELETE FROM families WHERE id = ?")) {
			jdbcTemplate.update(sql, familyId);
		}
		List.of(mom.getId(), kid.getId()).forEach(id -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", id));
	}

	@Test
	void sameRequestIsHandledOnlyOnceEvenWhenProcessedConcurrently() throws Exception {
		Long requestId = allowanceService.create(kid.getId(),
				new AllowanceCreateRequest(familyId, mom.getId(), 30000, null)).requestId();

		List<Object> results = Concurrently.run(
				() -> allowanceService.changeStatus(requestId, mom.getId(), new AllowanceStatusRequest(AllowanceStatus.SENT)),
				() -> allowanceService.changeStatus(requestId, mom.getId(),
						new AllowanceStatusRequest(AllowanceStatus.REJECTED)));

		assertThat(results).filteredOn(BusinessException.class::isInstance).singleElement()
				.extracting("errorCode").isEqualTo(ErrorCode.ALLOWANCE_ALREADY_HANDLED);
		assertThat(results).filteredOn(result -> !(result instanceof Throwable)).hasSize(1);
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder()
				.email(email)
				.password("encoded-password")
				.name(name)
				.build());
	}

}
