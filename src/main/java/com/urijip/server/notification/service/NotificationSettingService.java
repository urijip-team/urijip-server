package com.urijip.server.notification.service;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.urijip.server.global.exception.BusinessException;
import com.urijip.server.global.exception.ErrorCode;
import com.urijip.server.global.push.PushType;
import com.urijip.server.notification.dto.request.NotificationSettingUpdateRequest;
import com.urijip.server.notification.dto.response.NotificationSettingResponse;
import com.urijip.server.notification.entity.NotificationSetting;
import com.urijip.server.notification.repository.NotificationSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NotificationSettingService {

	private final NotificationSettingRepository notificationSettingRepository;

	@Transactional(readOnly = true)
	public NotificationSettingResponse getSettings(Long userId) {
		return notificationSettingRepository.findById(userId)
				.map(NotificationSettingResponse::from)
				.orElse(NotificationSettingResponse.ALL_ON);
	}

	// 처음 바꾸면 모두 켜진 설정을 만든 뒤 바꾼다. 스위치를 빠르게 눌러 요청이 동시에 와도 행을 두 번 만들다 실패하거나
	// 한쪽 변경이 사라지지 않도록, 잠금 없는 조회로 행이 없을 때만 만들고 잠가서 읽는다(LocationService.getOrCreate와 같다).
	@Transactional
	public NotificationSettingResponse update(Long userId, NotificationSettingUpdateRequest request) {
		if (!notificationSettingRepository.existsById(userId)) {
			notificationSettingRepository.insertIfAbsent(userId);
		}
		NotificationSetting setting = notificationSettingRepository.findForUpdateById(userId)
				.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		setting.update(request.chat(), request.schedule(), request.allowance(), request.notice(), request.place());
		return NotificationSettingResponse.from(setting);
	}

	// 이 종류의 푸시를 끈 회원을 뺀다. SOS와 문의 답변은 끌 수 없어 모두 받는다.
	@Transactional(readOnly = true)
	public Set<Long> filterReceivers(Collection<Long> userIds, PushType type) {
		Predicate<NotificationSetting> enabled = enabledCheck(type);
		if (enabled == null || userIds.isEmpty()) {
			return Set.copyOf(userIds);
		}
		Set<Long> disabled = notificationSettingRepository.findAllById(userIds).stream()
				.filter(enabled.negate())
				.map(NotificationSetting::getUserId)
				.collect(Collectors.toSet());
		return userIds.stream().filter(id -> !disabled.contains(id)).collect(Collectors.toSet());
	}

	// 공지 알림을 끈 회원. 공지 전체 푸시에서 뺀다.
	@Transactional(readOnly = true)
	public List<Long> getNoticeOffUserIds() {
		return notificationSettingRepository.findUserIdsWithNoticeOff();
	}

	// 설정으로 끌 수 있는 종류면 켜져 있는지 보는 조건, 끌 수 없으면 null.
	private Predicate<NotificationSetting> enabledCheck(PushType type) {
		return switch (type) {
			case CHAT -> NotificationSetting::isChat;
			case SCHEDULE -> NotificationSetting::isSchedule;
			case ALLOWANCE -> NotificationSetting::isAllowance;
			case NOTICE -> NotificationSetting::isNotice;
			case PLACE -> NotificationSetting::isPlace;
			case SOS, INQUIRY -> null;
		};
	}

}
