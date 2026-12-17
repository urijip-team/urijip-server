package com.urijip.server.sos.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.family.dto.request.FamilyCreateRequest;
import com.urijip.server.family.dto.request.FamilyJoinRequest;
import com.urijip.server.family.dto.response.FamilyResponse;
import com.urijip.server.family.service.FamilyService;
import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.repository.UserRepository;
import com.urijip.server.sos.dto.request.SosSendRequest;
import com.urijip.server.sos.dto.response.SosResponse;
import com.urijip.server.support.Concurrently;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// 가족 두 명이 같은 SOS의 해제를 동시에 누르는 경우. 각 요청이 트랜잭션을 커밋해야 하므로 테스트에 트랜잭션을 걸지 않고,
// 만든 행은 직접 지운다.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class SosConcurrencyTest {

	@Autowired
	private SosService sosService;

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
		mom = saveUser("sos-mom@example.com", "김엄마");
		dad = saveUser("sos-dad@example.com", "김아빠");
		FamilyResponse family = familyService.create(mom.getId(), new FamilyCreateRequest("우리집"));
		familyId = family.id();
		familyService.join(dad.getId(), new FamilyJoinRequest(family.inviteCode()));
	}

	@AfterEach
	void tearDown() {
		jdbcTemplate.update("DELETE FROM sos_alerts WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM chat_messages WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM family_members WHERE family_id = ?", familyId);
		jdbcTemplate.update("DELETE FROM families WHERE id = ?", familyId);
		List.of(mom, dad).forEach(user -> jdbcTemplate.update("DELETE FROM users WHERE id = ?", user.getId()));
	}

	@Test
	void resolvingSameSosTwiceAtOnceResolvesOnceAndRejectsTheOther() throws Exception {
		Long sosId = sosService.send(mom.getId(),
				new SosSendRequest(familyId, new BigDecimal("35.1595"), new BigDecimal("126.8526"))).sosId();

		List<Object> results = Concurrently.run(() -> sosService.resolve(sosId, mom.getId()),
				() -> sosService.resolve(sosId, dad.getId()));

		assertThat(results).filteredOn(SosResponse.class::isInstance).singleElement()
				.isInstanceOfSatisfying(SosResponse.class, resolved -> assertThat(jdbcTemplate
						.queryForObject("SELECT resolved_by FROM sos_alerts WHERE id = ?", Long.class, sosId))
						.isEqualTo(resolved.resolvedBy().userId()));
		assertThat(results).filteredOn(result -> !(result instanceof SosResponse)).singleElement()
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.SOS_ALREADY_RESOLVED));
	}

	private User saveUser(String email, String name) {
		return userRepository.save(User.builder().email(email).password("encoded-password").name(name).build());
	}

}
