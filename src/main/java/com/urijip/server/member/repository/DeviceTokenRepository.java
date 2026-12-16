package com.urijip.server.member.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.urijip.server.member.entity.DeviceToken;
import com.urijip.server.member.entity.Role;
import com.urijip.server.member.entity.UserStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

	Optional<DeviceToken> findByFcmToken(String fcmToken);

	// 토큰이 없으면 넣고, 있으면 그 토큰의 회원·플랫폼·갱신 시각을 바꾼다. 같은 토큰이 동시에 등록돼도
	// fcm_token 유니크 제약 오류가 나지 않도록 한 문장으로 한다. 네이티브라 enum은 이름(문자열)으로 넘긴다.
	@Modifying
	@Query(value = """
			insert into device_tokens (user_id, fcm_token, platform, updated_at)
			values (:userId, :fcmToken, :platform, :updatedAt) as new
			on duplicate key update user_id = new.user_id, platform = new.platform, updated_at = new.updated_at
			""", nativeQuery = true)
	int upsert(@Param("userId") Long userId, @Param("fcmToken") String fcmToken, @Param("platform") String platform,
			@Param("updatedAt") LocalDateTime updatedAt);

	long deleteByFcmTokenAndUserId(String fcmToken, Long userId);

	long deleteByUserId(Long userId);

	@Query("select t.fcmToken from DeviceToken t where t.user.id in :userIds and t.user.status = :status")
	List<String> findFcmTokensByUserIdsAndStatus(@Param("userIds") Collection<Long> userIds,
			@Param("status") UserStatus status);

	@Query("select t.fcmToken from DeviceToken t where t.user.role = :role and t.user.status = :status")
	List<String> findFcmTokensByUserRoleAndStatus(@Param("role") Role role, @Param("status") UserStatus status);

	// excludedUserIds는 비어 있으면 안 된다. 빈 목록이면 위 쿼리를 쓴다.
	@Query("""
			select t.fcmToken from DeviceToken t
			where t.user.role = :role and t.user.status = :status and t.user.id not in :excludedUserIds
			""")
	List<String> findFcmTokensByUserRoleAndStatusExcluding(@Param("role") Role role,
			@Param("status") UserStatus status, @Param("excludedUserIds") Collection<Long> excludedUserIds);

	@Modifying
	@Query("delete from DeviceToken t where t.fcmToken in :fcmTokens")
	int deleteByFcmTokens(@Param("fcmTokens") Collection<String> fcmTokens);

}
