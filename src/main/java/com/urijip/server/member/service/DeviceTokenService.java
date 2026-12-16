package com.urijip.server.member.service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import com.urijip.server.member.dto.request.DeviceTokenRequest;
import com.urijip.server.member.entity.Role;
import com.urijip.server.member.entity.User;
import com.urijip.server.member.entity.UserStatus;
import com.urijip.server.member.repository.DeviceTokenRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceTokenService {

	private final DeviceTokenRepository deviceTokenRepository;
	private final UserService userService;

	// 같은 토큰이 다른 회원에게 있으면 이 회원 것으로 옮긴다(한 기기에서 계정을 바꾼 경우).
	// 앱이 같은 토큰을 동시에 등록해도 실패하지 않도록 조회 없이 upsert 한 번으로 처리한다.
	@Transactional
	public void register(Long userId, DeviceTokenRequest request) {
		User user = userService.getUser(userId);

		deviceTokenRepository.upsert(user.getId(), request.fcmToken(), request.platform().name(), LocalDateTime.now());
	}

	// 푸시를 받을 회원들의 기기 토큰. 한 회원이 기기를 여러 대 쓰면 토큰도 여러 개다.
	// 정지된 회원은 뺀다. API로 막힌 회원에게 채팅 내용 같은 가족 소식이 푸시로 새지 않게 하려고.
	@Transactional(readOnly = true)
	public List<String> getTokens(Collection<Long> userIds) {
		if (userIds.isEmpty()) {
			return List.of();
		}
		return deviceTokenRepository.findFcmTokensByUserIdsAndStatus(userIds, UserStatus.ACTIVE);
	}

	// 전체 푸시를 받을 기기 토큰. 관리자와 정지·탈퇴한 회원, excludedUserIds(알림을 끈 회원)는 뺀다.
	@Transactional(readOnly = true)
	public List<String> getActiveUserTokens(Collection<Long> excludedUserIds) {
		if (excludedUserIds.isEmpty()) {
			return deviceTokenRepository.findFcmTokensByUserRoleAndStatus(Role.USER, UserStatus.ACTIVE);
		}
		return deviceTokenRepository.findFcmTokensByUserRoleAndStatusExcluding(Role.USER, UserStatus.ACTIVE,
				excludedUserIds);
	}

	// FCM이 다시 쓸 수 없다고 알려 준 토큰을 지운다. 누구의 토큰인지는 따지지 않는다.
	@Transactional
	public void deleteTokens(Collection<String> fcmTokens) {
		if (!fcmTokens.isEmpty()) {
			deviceTokenRepository.deleteByFcmTokens(fcmTokens);
		}
	}

}
