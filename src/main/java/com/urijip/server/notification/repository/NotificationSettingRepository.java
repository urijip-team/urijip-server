package com.urijip.server.notification.repository;

import java.util.List;
import java.util.Optional;

import com.urijip.server.notification.entity.NotificationSetting;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationSettingRepository extends JpaRepository<NotificationSetting, Long> {

	// 설정 행이 없으면 모두 켜진 행을 만든다. 이미 있으면(동시에 다른 요청이 만들었어도) 넣지 않는다.
	// 회원이 없으면 FK 오류도 무시되어 0이다.
	@Modifying
	@Query(value = """
			insert ignore into notification_settings (user_id, chat, schedule, allowance, notice, place)
			values (:userId, true, true, true, true, true)
			""", nativeQuery = true)
	int insertIfAbsent(@Param("userId") Long userId);

	// 행을 잠가(SELECT ... FOR UPDATE) 같은 회원의 설정 변경을 한 번에 하나씩 처리한다. 잠근 뒤에는 커밋된 최신 값을 읽는다.
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select s from NotificationSetting s where s.userId = :userId")
	Optional<NotificationSetting> findForUpdateById(@Param("userId") Long userId);

	@Query("select s.userId from NotificationSetting s where s.notice = false")
	List<Long> findUserIdsWithNoticeOff();

}
