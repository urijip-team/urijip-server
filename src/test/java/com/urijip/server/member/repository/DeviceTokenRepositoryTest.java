package com.urijip.server.member.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.urijip.server.TestcontainersConfiguration;
import com.urijip.server.global.config.JpaAuditingConfig;
import com.urijip.server.member.entity.DeviceToken;
import com.urijip.server.member.entity.Platform;
import com.urijip.server.member.entity.Role;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.entity.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

@DataJpaTest
@Import({TestcontainersConfiguration.class, JpaAuditingConfig.class})
class DeviceTokenRepositoryTest {

	@Autowired
	private DeviceTokenRepository deviceTokenRepository;

	@Autowired
	private UserRepository userRepository;

	private User mom;

	@BeforeEach
	void setUp() {
		mom = saveUser("mom@example.com", "김엄마");
	}

	@Test
	void savedTokenKeepsUserTokenAndPlatform() {
		DeviceToken saved = deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.IOS));

		assertThat(saved.getId()).isNotNull();
		assertThat(saved.getUser().getId()).isEqualTo(mom.getId());
		assertThat(saved.getFcmToken()).isEqualTo("fcm-1");
		assertThat(saved.getPlatform()).isEqualTo(Platform.IOS);
	}

	@Test
	void savedTokenGetsUpdatedAt() {
		DeviceToken saved = deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.IOS));

		assertThat(saved.getUpdatedAt()).isCloseTo(LocalDateTime.now(), within(5, ChronoUnit.SECONDS));
	}

	@Test
	void oneUserCanHaveSeveralTokens() {
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-2", Platform.IOS));

		assertThat(deviceTokenRepository.count()).isEqualTo(2);
	}

	@Test
	void upsertInsertsNewTokenAndUpdatesExistingOne() {
		User dad = saveUser("dad@example.com", "김아빠");
		LocalDateTime first = LocalDateTime.of(2026, 12, 17, 8, 0);
		LocalDateTime second = first.plusHours(1);

		deviceTokenRepository.upsert(mom.getId(), "fcm-1", "ANDROID", first);
		deviceTokenRepository.upsert(dad.getId(), "fcm-1", "IOS", second);

		assertThat(deviceTokenRepository.findAll()).singleElement().satisfies(token -> {
			assertThat(token.getUser().getId()).isEqualTo(dad.getId());
			assertThat(token.getPlatform()).isEqualTo(Platform.IOS);
			assertThat(token.getUpdatedAt()).isEqualTo(second);
		});
	}

	@Test
	void duplicatedFcmTokenIsRejectedByUniqueConstraint() {
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));
		User dad = saveUser("dad@example.com", "김아빠");

		assertThatThrownBy(() -> deviceTokenRepository
				.saveAndFlush(new DeviceToken(dad, "fcm-1", Platform.ANDROID)))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	void findByFcmTokenReturnsSavedToken() {
		DeviceToken saved = deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));

		assertThat(deviceTokenRepository.findByFcmToken("fcm-1"))
				.get()
				.extracting(DeviceToken::getId)
				.isEqualTo(saved.getId());
	}

	@Test
	void findByFcmTokenReturnsEmptyForUnknownToken() {
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));

		assertThat(deviceTokenRepository.findByFcmToken("fcm-2")).isEmpty();
	}

	@Test
	void deleteByFcmTokenAndUserIdDeletesOwnToken() {
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));

		long deleted = deviceTokenRepository.deleteByFcmTokenAndUserId("fcm-1", mom.getId());

		assertThat(deleted).isEqualTo(1);
		assertThat(deviceTokenRepository.count()).isZero();
	}

	@Test
	void deleteByFcmTokenAndUserIdKeepsTokenOfAnotherUser() {
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));
		User dad = saveUser("dad@example.com", "김아빠");

		long deleted = deviceTokenRepository.deleteByFcmTokenAndUserId("fcm-1", dad.getId());

		assertThat(deleted).isZero();
		assertThat(deviceTokenRepository.count()).isEqualTo(1);
	}

	@Test
	void deleteByUserIdDeletesAllTokensOfUser() {
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-2", Platform.IOS));

		long deleted = deviceTokenRepository.deleteByUserId(mom.getId());

		assertThat(deleted).isEqualTo(2);
		assertThat(deviceTokenRepository.count()).isZero();
	}

	@Test
	void deleteByUserIdKeepsTokensOfAnotherUser() {
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "fcm-1", Platform.ANDROID));
		User dad = saveUser("dad@example.com", "김아빠");

		long deleted = deviceTokenRepository.deleteByUserId(dad.getId());

		assertThat(deleted).isZero();
		assertThat(deviceTokenRepository.count()).isEqualTo(1);
	}

	@Test
	void findFcmTokensByUserIdsAndStatusReturnsTokensOfThoseUsers() {
		User dad = saveUser("dad@example.com", "김아빠");
		User kid = saveUser("kid@example.com", "김첫째");
		User grandma = saveUser("grandma@example.com", "김할머니");
		grandma.changeStatus(UserStatus.SUSPENDED);
		deviceTokenRepository.save(new DeviceToken(mom, "mom-phone", Platform.ANDROID));
		deviceTokenRepository.save(new DeviceToken(mom, "mom-tablet", Platform.IOS));
		deviceTokenRepository.save(new DeviceToken(dad, "dad-phone", Platform.IOS));
		deviceTokenRepository.save(new DeviceToken(grandma, "grandma-phone", Platform.IOS));
		deviceTokenRepository.saveAndFlush(new DeviceToken(kid, "kid-phone", Platform.ANDROID));

		assertThat(deviceTokenRepository.findFcmTokensByUserIdsAndStatus(
				List.of(mom.getId(), dad.getId(), grandma.getId()), UserStatus.ACTIVE))
				.containsExactlyInAnyOrder("mom-phone", "mom-tablet", "dad-phone");
	}

	@Test
	void findFcmTokensByUserRoleAndStatusReturnsOnlyMatchingUsers() {
		User suspended = saveUser("suspended@example.com", "정지");
		suspended.changeStatus(UserStatus.SUSPENDED);
		User admin = saveUser("admin@example.com", "관리자");
		ReflectionTestUtils.setField(admin, "role", Role.ADMIN);
		deviceTokenRepository.save(new DeviceToken(mom, "mom-phone", Platform.ANDROID));
		deviceTokenRepository.save(new DeviceToken(suspended, "suspended-phone", Platform.IOS));
		deviceTokenRepository.saveAndFlush(new DeviceToken(admin, "admin-phone", Platform.IOS));

		assertThat(deviceTokenRepository.findFcmTokensByUserRoleAndStatus(Role.USER, UserStatus.ACTIVE))
				.containsExactly("mom-phone");
	}

	@Test
	void findFcmTokensByUserRoleAndStatusExcludingSkipsGivenUsers() {
		User dad = saveUser("dad@example.com", "김아빠");
		User kid = saveUser("kid@example.com", "김첫째");
		deviceTokenRepository.save(new DeviceToken(mom, "mom-phone", Platform.ANDROID));
		deviceTokenRepository.save(new DeviceToken(dad, "dad-phone", Platform.IOS));
		deviceTokenRepository.saveAndFlush(new DeviceToken(kid, "kid-phone", Platform.ANDROID));

		assertThat(deviceTokenRepository.findFcmTokensByUserRoleAndStatusExcluding(Role.USER, UserStatus.ACTIVE,
				List.of(dad.getId(), kid.getId()))).containsExactly("mom-phone");
	}

	@Test
	void deleteByFcmTokensDeletesOnlyThoseTokens() {
		deviceTokenRepository.save(new DeviceToken(mom, "gone-1", Platform.ANDROID));
		deviceTokenRepository.save(new DeviceToken(mom, "gone-2", Platform.IOS));
		deviceTokenRepository.saveAndFlush(new DeviceToken(mom, "alive", Platform.ANDROID));

		assertThat(deviceTokenRepository.deleteByFcmTokens(List.of("gone-1", "gone-2", "unknown"))).isEqualTo(2);

		assertThat(deviceTokenRepository.findAll()).extracting(DeviceToken::getFcmToken).containsExactly("alive");
	}

	private User saveUser(String email, String name) {
		return userRepository.saveAndFlush(User.builder()
				.email(email)
				.password("encoded-password")
				.name(name)
				.build());
	}

}
